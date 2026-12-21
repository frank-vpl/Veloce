package bridge

import (
	"com.pira.veloce/core/internal/feed"
	"encoding/json"
	lb "github.com/sagernet/sing-box/experimental/libbox"
	"testing"
)

func TestConfigAgainstLibbox(t *testing.T) {
	tmp := t.TempDir()
	if err := lb.Setup(&lb.SetupOptions{BasePath: tmp, WorkingPath: tmp, TempPath: tmp, LogMaxLines: 128}); err != nil {
		t.Fatal(err)
	}
	p := feed.Policy{DNS: "https://1.1.1.1/dns-query", Bootstrap: "1.1.1.1", IPStrategy: "prefer_ipv4", Stack: "system", MTU: 1500, Iran: "off"}
	if data, err := json.Marshal(p); err != nil || ValidatePolicy(string(data)) != nil {
		t.Fatal("policy")
	}
	for _, txt := range []string{"trojan://demo@203.0.113.1:443?sni=example.com",
		"vless://11111111-2222-4333-8444-555555555555@node.test:443?security=tls&sni=node.test&type=ws",
		"ss://aes-128-gcm:demo@203.0.113.2:443"} {
		r, err := feed.Parse(txt)
		if err != nil {
			t.Fatal(err)
		}
		raw, err := feed.Build(r.Nodes[0].Out, p, tmp)
		if err != nil {
			t.Fatal(err)
		}
		if err = lb.CheckConfig(raw); err != nil {
			t.Fatal(err)
		}
	}
}
