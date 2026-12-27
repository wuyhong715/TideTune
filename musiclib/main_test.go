// SPDX-License-Identifier: AGPL-3.0-only

package main

import (
	"bytes"
	"encoding/json"
	"strings"
	"testing"
)

func TestSearchAdapters(t *testing.T) {
	tests := []struct {
		source, method, host, id, response string
	}{
		{"netease", "POST", "interface3.music.163.com", "123",
			`{"code":200,"result":{"songs":[{"id":123,"name":"静音","dt":6000,"privilege":{"fl":1},"ar":[{"name":"Test"}]}]}}`},
		{"qq", "POST", "u.y.qq.com", "TestMID",
			`{"code":0,"req_1":{"code":0,"data":{"body":{"song":{"list":[{"mid":"TestMID","name":"静音","interval":6,"singer":[{"name":"Test"}]}]}}}}}`},
		{"kugou", "GET", "songsearch.kugou.com", "abcd",
			`{"status":1,"data":{"lists":[{"SongName":"<em>静</em>音","FileHash":"abcd","SingerName":"Test","Duration":6}]}}`},
		{"kuwo", "GET", "www.kuwo.cn", "345",
			`{"abslist":[{"MUSICRID":"MUSIC_345","SONGNAME":"静音","ARTIST":"Test","DURATION":"6","bitSwitch":1}]}`},
		{"joox", "GET", "cache.api.joox.com", "a+b_==",
			`{"section_list":[{"item_list":[{"song":[{"song_info":{"id":"a+b_==","name":"静音","artist_list":[{"name":"Test"}],"play_duration":6}}]}]}]}`},
	}
	for _, tt := range tests {
		t.Run(tt.source, func(t *testing.T) {
			var out bytes.Buffer
			command, _ := json.Marshal(query{tt.source, "钢琴"})
			if err := run(strings.NewReader(string(command)+"\n"+tt.response), &out); err != nil {
				t.Fatal(err)
			}
			if strings.Contains(strings.ToLower(out.String()), "cookie") {
				t.Fatal("unexpected cookie in output")
			}
			d := json.NewDecoder(&out)
			var req request
			var songs []song
			if d.Decode(&req) != nil || req.Method != tt.method || req.Host != tt.host || req.Path == "" {
				t.Fatal("unexpected route")
			}
			if d.Decode(&songs) != nil || len(songs) != 1 || songs[0] != (song{tt.id, "静音", "Test", "", 6}) {
				t.Fatal("unexpected parsed metadata")
			}
		})
	}
}

func TestRejectInvalidInputs(t *testing.T) {
	for _, raw := range []string{
		`{"platform":"other","keyword":"a"}` + "\n{}",
		`{"platform":"netease","keyword":" "}` + "\n{}",
		`{"platform":"joox","keyword":"a"}` + "\n<html>",
		`{"platform":"kuwo","keyword":"a"}` + "\n" + strings.Repeat(" ", 2<<20) + "{}",
	} {
		if run(strings.NewReader(raw), &bytes.Buffer{}) == nil {
			t.Fatal("unexpected input accepted")
		}
	}
}
