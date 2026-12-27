// SPDX-License-Identifier: AGPL-3.0-only

// Command musiclib converts a keyword into a search request and an API response
// into track metadata. Its caller owns HTTP. It has no socket or cookie API.
package main

import (
	"bufio"
	"bytes"
	"encoding/json"
	"errors"
	"io"
	"net/http"
	"os"
	"strings"
	"time"
	"unicode/utf8"

	"github.com/guohuiyuan/music-lib/joox"
	"github.com/guohuiyuan/music-lib/kugou"
	"github.com/guohuiyuan/music-lib/kuwo"
	"github.com/guohuiyuan/music-lib/model"
	"github.com/guohuiyuan/music-lib/netease"
	"github.com/guohuiyuan/music-lib/qq"
)

var searches = map[string]func(string) ([]model.Song, error){
	"netease": netease.Search,
	"qq":      qq.Search,
	"kugou":   kugou.Search,
	"kuwo":    kuwo.Search,
	"joox":    joox.Search,
}

type query struct {
	Platform string `json:"platform"`
	Keyword  string `json:"keyword"`
}

type request struct {
	Method string `json:"method"`
	Host   string `json:"host"`
	Path   string `json:"path"`
	Query  string `json:"query"`
	Body   string `json:"body"`
}

type song struct {
	ID       string `json:"id"`
	Name     string `json:"name"`
	Artist   string `json:"artist"`
	Album    string `json:"album"`
	Duration int    `json:"duration"`
}

type exchange struct {
	reader *bufio.Reader
	writer *json.Encoder
	first  *request
	data   []byte
}

var errInvalid = errors.New("invalid search exchange")

// RoundTrip replaces the library's default HTTP transport. No headers, cookies,
// redirects, or media addresses cross this boundary. Some providers retry empty
// searches internally. Reuse the original metadata without repeating the call.
func (x *exchange) RoundTrip(r *http.Request) (*http.Response, error) {
	if r.Body != nil {
		defer r.Body.Close()
	}
	if x.first == nil {
		msg := request{
			Method: r.Method,
			Host:   r.URL.Host,
			Path:   r.URL.EscapedPath(),
			Query:  r.URL.RawQuery,
		}
		if r.Body != nil {
			body, err := io.ReadAll(io.LimitReader(r.Body, 16385))
			if err != nil || len(body) > 16384 {
				return nil, errInvalid
			}
			msg.Body = string(body)
		}
		if err := x.writer.Encode(msg); err != nil {
			return nil, err
		}
		x.first = &msg
		const limit = 2 << 20
		data, err := io.ReadAll(io.LimitReader(x.reader, limit+1))
		if err != nil || len(data) > limit || !json.Valid(data) {
			return nil, errInvalid
		}
		x.data = data
	}
	if x.data == nil || r.Method != x.first.Method || r.URL.Host != x.first.Host || r.URL.EscapedPath() != x.first.Path {
		return nil, errInvalid
	}
	return &http.Response{
		StatusCode: http.StatusOK,
		Header:     make(http.Header),
		Body:       io.NopCloser(bytes.NewReader(x.data)),
	}, nil
}

func run(in io.Reader, out io.Writer) error {
	x := &exchange{reader: bufio.NewReader(in), writer: json.NewEncoder(out)}
	line, err := x.reader.ReadSlice('\n')
	var q query
	if err != nil || json.Unmarshal(line, &q) != nil {
		return errInvalid
	}
	search := searches[q.Platform]
	q.Keyword = strings.TrimSpace(q.Keyword)
	if search == nil || q.Keyword == "" || utf8.RuneCountInString(q.Keyword) > 120 {
		return errInvalid
	}

	original := http.DefaultTransport
	http.DefaultTransport = x
	defer func() { http.DefaultTransport = original }()
	found, err := search(q.Keyword)
	if err != nil || x.data == nil {
		return errInvalid
	}
	results := make([]song, 0, min(len(found), 50))
	for _, item := range found {
		if item.Source != q.Platform || item.IsInvalid || len(item.ID) > 128 ||
			len(item.Name)+len(item.Artist)+len(item.Album) > 4096 {
			continue
		}
		results = append(results, song{item.ID, item.Name, item.Artist, item.Album, item.Duration})
		if len(results) == 50 {
			break
		}
	}
	return x.writer.Encode(results)
}

func main() {
	// A dead caller, stalled pipe, or malformed provider response must not leave a resident process.
	timer := time.AfterFunc(35*time.Second, func() { os.Exit(2) })
	defer timer.Stop()
	if run(os.Stdin, os.Stdout) != nil {
		os.Exit(1)
	}
}
