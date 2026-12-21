package feed

import (
	"encoding/base64"
	"encoding/json"
	"strings"
	"testing"
)

const link1 = "vless://11111111-2222-4333-8444-555555555555@node.test:443?security=tls&sni=front.test&type=ws&host=edge.test&path=%2Fa#London%201"
const link2 = "trojan://p%40ss@[2001:db8::1]:443?sni=node.test#Oslo"

func one(t *testing.T, s string) Node {
	t.Helper()
	r, e := Parse(s)
	if e != nil || len(r.Nodes) != 1 {
		t.Fatalf("expected one node: %v, %d", e, len(r.Nodes))
	}
	return r.Nodes[0]
}
func TestLayers(t *testing.T) {
	raw := link1 + "\r\n" + link2 + "\n" + link1 + "\nbad://not-valid"
	for _, enc := range []*base64.Encoding{base64.StdEncoding, base64.RawStdEncoding, base64.URLEncoding, base64.RawURLEncoding} {
		for _, s := range []string{raw, enc.EncodeToString([]byte(raw)), enc.EncodeToString([]byte(enc.EncodeToString([]byte(raw))))} {
			r, e := Parse(s)
			if e != nil || len(r.Nodes) != 2 || r.Repeated != 1 || r.Skipped != 1 {
				t.Fatalf("unexpected result: %v", e)
			}
			if r.Nodes[0].Name != "London 1" || obj(r.Nodes[0].Out["transport"])["path"] != "/a" ||
				r.Nodes[1].Server != "2001:db8::1" || r.Nodes[1].Out["password"] != "p@ss" {
				t.Fatal("URI fields")
			}
		}
	}
}
func TestFormats(t *testing.T) {
	enc := func(s string) string { return base64.RawURLEncoding.EncodeToString([]byte(s)) }
	for _, v := range []struct{ s, kind string }{
		{"ss://" + enc("aes-256-gcm:p@ss") + "@a.test:8080#A", "shadowsocks"},
		{"ss://" + enc("aes-256-gcm:p@ss@a.test:8080"), "shadowsocks"},
		{"vmess://" + enc("{\"add\":\"x.test\",\"port\":\"443\",\"id\":\"11111111-2222-4333-8444-555555555555\",\"net\":\"ws\",\"tls\":\"tls\"}"), "vmess"},
		{"hy2://abc@a.test:443?sni=b.test", "hysteria2"},
		{"tuic://11111111-2222-4333-8444-555555555555:pw@a.test:443", "tuic"},
		{"anytls://pw@a.test:443", "anytls"},
		{"socks5://u:p@a.test:1080", "socks"},
		{"https://u:p@a.test:8443", "http"},
		{"{\"servers\":[{\"server\":\"a.test\",\"server_port\":22,\"method\":\"aes-128-gcm\",\"password\":\"p\"}]}", "shadowsocks"},
		{"proxies:\n  - {name: alpha, type: trojan, server: a.test, port: 443, password: abc}\n", "trojan"},
		{"{\"outbounds\":[{\"protocol\":\"trojan\",\"settings\":{\"servers\":[{\"address\":\"a.test\",\"port\":443,\"password\":\"pw\"}]},\"streamSettings\":{\"security\":\"tls\"}}]}", "trojan"},
	} {
		if x := one(t, v.s); x.Type != v.kind {
			t.Errorf("want %s", v.kind)
		}
	}
}
func TestTrustBoundary(t *testing.T) {
	v := one(t, "{\"outbounds\":[{\"type\":\"direct\"},{\"type\":\"socks\",\"server\":\"s.test\",\"server_port\":1080,\"detour\":\"evil\",\"bind_interface\":\"evil\",\"domain_resolver\":\"evil\"}],\"inbounds\":[{\"type\":\"mixed\"}]}")
	raw, _ := json.Marshal(v.Out)
	if strings.Contains(string(raw), "evil") {
		t.Fatal("unexpected external setting")
	}
	for _, s := range []string{"", strings.Repeat("x", MaxBytes+1), "unknown://foo", "vless://id@missing-port",
		"trojan://pw@a.test:65536", "vless://id@x:80?type=xhttp", "hy2://p@a.test?insecure=1",
		"ss://invalid", "https://example.test/secret", "{\"type\":\"direct\"}"} {
		if _, e := Parse(s); e == nil {
			t.Error("expected rejected input")
		}
	}
}
func testPolicy() Policy {
	return Policy{DNS: "https://1.1.1.1/dns-query", Bootstrap: "9.9.9.9", MTU: 1500, Stack: "system", Iran: "off"}
}
func TestRoutes(t *testing.T) {
	for _, tc := range []struct {
		mode     string
		site, ip bool
		count    int
	}{
		{"off", true, true, 0}, {"custom", true, false, 1}, {"custom", false, true, 1}, {"auto", false, false, 2},
	} {
		p := testPolicy()
		p.Iran = tc.mode
		p.GeoIP = tc.ip
		p.GeoSite = tc.site
		cfg, e := Build(one(t, link1).Out, p, "/rules")
		if e != nil {
			t.Fatal(e)
		}
		var doc M
		if json.Unmarshal([]byte(cfg), &doc) != nil {
			t.Fatal("json")
		}
		route := obj(doc["route"])
		if route["final"] != "proxy" || len(list(route["rule_set"])) != tc.count {
			t.Fatal(tc.mode)
		}
		if obj(list(obj(doc["dns"])["servers"])[1])["detour"] != "proxy" {
			t.Fatal("DNS bypass")
		}
		if strings.Contains(cfg, "geoip-ir") != (tc.mode == "auto" || tc.mode == "custom" && tc.ip) {
			t.Fatal("geoip toggle")
		}
		if strings.Contains(cfg, "geosite-ir") != (tc.mode == "auto" || tc.mode == "custom" && tc.site) {
			t.Fatal("geosite toggle")
		}
	}
}
func TestDNS(t *testing.T) {
	for _, s := range []string{"9.9.9.9", "2001:db8::1", "tls://dns.example", "udp://[2001:db8::1]:53", "tcp://dns.example:5353", "https://dns.example/dns-query"} {
		if _, err := DNSOptions(s); err != nil {
			t.Errorf("valid resolver %s", s)
		}
	}
	for _, s := range []string{"", "ftp://x", "http://not-secure", "tls://a:100000", "udp://u:p@host", "dns.example"} {
		if _, err := DNSOptions(s); err == nil {
			t.Errorf("invalid resolver %s", s)
		}
	}
}
func FuzzRead(f *testing.F) {
	f.Add(link1)
	f.Add(link2)
	f.Add("[]")
	f.Fuzz(func(t *testing.T, s string) {
		if len(s) < 65536 {
			_, _ = Parse(s)
		}
	})
}
