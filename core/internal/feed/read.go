// Subscription and share-link parsing into sing-box outbounds.
package feed

import (
	"crypto/sha256"
	"encoding/base64"
	"encoding/json"
	"errors"
	"fmt"
	"net"
	"net/url"
	"strconv"
	"strings"
	"unicode"
	"unicode/utf8"

	"gopkg.in/yaml.v3"
)

type M = map[string]any

type Node struct {
	ID     string
	Name   string
	Type   string
	Server string
	Port   int
	Out    M
}

type Result struct {
	Nodes    []Node
	Skipped  int
	Repeated int
}

const MaxBytes = 4 << 20
const MaxNodes = 1500

func str(v any) string {
	switch x := v.(type) {
	case string:
		return x
	case float64, int, int64, bool, uint64:
		return fmt.Sprint(x)
	}
	return ""
}
func num(v any) int { n, _ := strconv.Atoi(str(v)); return n }
func first(ss ...string) string {
	for _, s := range ss {
		if s != "" {
			return s
		}
	}
	return ""
}
func put(m M, k string, v any) {
	if v != nil && str(v) != "" {
		m[k] = v
	}
}
func obj(v any) M      { a, _ := v.(M); return a }
func list(v any) []any { a, _ := v.([]any); return a }
func words(v any) []string {
	var a []string
	if x, ok := v.([]string); ok {
		return x
	}
	if str(v) != "" {
		for _, s := range strings.Split(str(v), ",") {
			if x := strings.TrimSpace(s); x != "" {
				a = append(a, x)
			}
		}
	}
	for _, s := range list(v) {
		if str(s) != "" {
			a = append(a, str(s))
		}
	}
	return a
}
func truth(v any) bool { s := strings.ToLower(str(v)); return s == "1" || s == "true" || s == "yes" }
func decode(s string) string {
	s = strings.Map(func(r rune) rune {
		if unicode.IsSpace(r) {
			return -1
		}
		return r
	}, s)
	s = strings.NewReplacer("-", "+", "_", "/").Replace(strings.TrimRight(s, "="))
	v, e := base64.RawStdEncoding.DecodeString(s)
	if e != nil || !utf8.Valid(v) {
		return ""
	}
	return strings.TrimSpace(string(v))
}
func clean(s string) string {
	x := []rune(strings.Map(func(r rune) rune {
		if unicode.IsControl(r) || unicode.In(r, unicode.Cf) {
			return -1
		}
		return r
	}, s))
	if len(x) > 90 {
		x = x[:90]
	}
	return strings.TrimSpace(string(x))
}
func hostOK(s string) bool {
	if net.ParseIP(s) != nil {
		return true
	}
	return len(s) > 0 && len(s) <= 253 && !strings.ContainsAny(s, " \t\r\n/@?#:\\\x00")
}
func Parse(input string) (Result, error) {
	var r Result
	if len(input) > MaxBytes || !utf8.ValidString(input) {
		return r, errors.New("invalid or oversized document")
	}
	seen := map[string]bool{}
	native := func(m M, kind string) {
		if len(r.Nodes) >= MaxNodes {
			r.Skipped++
			return
		}
		n, e := Native(m, kind, "")
		if e != nil {
			r.Skipped++
			return
		}
		if seen[n.ID] {
			r.Repeated++
			return
		}
		seen[n.ID] = true
		r.Nodes = append(r.Nodes, n)
	}
	add := func(m M) {
		if m["type"] == "wireguard" {
			delete(m, "listen_port")
			native(m, "endpoint")
			return
		}
		if len(r.Nodes) >= MaxNodes {
			r.Skipped++
			return
		}
		out := normalize(m)
		if out == nil {
			r.Skipped++
			return
		}
		raw, _ := json.Marshal(out)
		key := fmt.Sprintf("%x", sha256.Sum256(raw))
		if seen[key] {
			r.Repeated++
			return
		}
		seen[key] = true
		name := first(clean(str(m["tag"])), clean(str(m["name"])), str(out["server"]))
		r.Nodes = append(r.Nodes, Node{key, name, str(out["type"]), str(out["server"]), num(out["server_port"]), out})
	}
	var visit func(any, int)
	visit = func(v any, d int) {
		if d > 8 {
			r.Skipped++
			return
		}
		switch z := v.(type) {
		case []any:
			for _, e := range z {
				visit(e, d+1)
			}
		case string:
			add(link(strings.TrimSpace(z)))
		case M:
			if a, b := list(z["outbounds"]), list(z["endpoints"]); len(a)+len(b) > 0 {
				for _, item := range a {
					visit(item, d+1)
				}
				for _, item := range b {
					if str(obj(item)["type"]) == "wireguard" {
						add(obj(item))
					} else {
						r.Skipped++
					}
				}
				return
			}
			for _, k := range []string{"servers", "proxies", "links", "configs", "data", "nodes"} {
				if entries, ok := z[k].([]any); ok {
					for _, e := range entries {
						if k == "servers" && obj(e) != nil && obj(e)["method"] != nil {
							v := obj(e)
							v["type"] = "shadowsocks"
							v["tag"] = v["remarks"]
							add(v)
						} else {
							visit(e, d+1)
						}
					}
					return
				}
			}
			switch {
			case z["protocol"] != nil && z["settings"] != nil:
				for _, converted := range xrayAll(z) {
					add(converted)
				}
			case z["add"] != nil && z["id"] != nil:
				add(vmess(z))
			case z["type"] != nil && z["port"] != nil:
				add(clash(z))
			case z["type"] == nil && z["method"] != nil:
				z["type"] = "shadowsocks"
				z["tag"] = z["remarks"]
				add(z)
			case IsOutbound(str(z["type"])) && z["detour"] == nil && z["bind_interface"] == nil && z["domain_resolver"] == nil:
				if z["type"] == "ssh" && len(words(z["host_key"])) == 0 {
					r.Skipped++
					return
				}
				native(z, "outbound")
			default:
				add(z)
			}
		default:
			r.Skipped++
		}
	}
	s := strings.TrimSpace(strings.TrimPrefix(input, "\ufeff"))
	for i := 0; i < 3 && s != "" && !strings.Contains(s, ":") && !strings.HasPrefix(s, "["); i++ {
		decoded := decode(s)
		if decoded == "" {
			break
		}
		s = decoded
	}
	var doc any
	switch {
	case s == "":
		return r, errors.New("empty document")
	case strings.HasPrefix(strings.ToLower(s), "[interface]"):
		native(wgINI(s), "endpoint")
	case json.Unmarshal([]byte(s), &doc) == nil:
		visit(doc, 0)
	case strings.Contains(s, "proxies:") || strings.HasPrefix(s, "---") || strings.HasPrefix(s, "- type:") || strings.HasPrefix(s, "- name:") || strings.HasPrefix(s, "outbounds:"):
		if yaml.Unmarshal([]byte(s), &doc) != nil {
			return r, errors.New("invalid YAML")
		}
		visit(doc, 0)
	default:
		for _, line := range strings.Split(s, "\n") {
			line = strings.TrimSpace(line)
			if line == "" || strings.HasPrefix(line, "#") || strings.HasPrefix(line, "//") {
				continue
			}
			if strings.HasPrefix(line, "- ") {
				line = strings.TrimSpace(line[2:])
			}
			if strings.HasPrefix(line, "{") && json.Unmarshal([]byte(line), &doc) == nil {
				visit(doc, 0)
				continue
			}
			if !strings.Contains(line, "://") {
				line = decode(line)
			}
			for _, v := range strings.Split(line, "\n") {
				add(link(strings.TrimSpace(v)))
			}
		}
	}
	if len(r.Nodes) == 0 {
		return r, errors.New("no compatible servers")
	}
	return r, nil
}

// Copy only connection fields. Subscription documents never control routes,
// listeners, management endpoints, local files or the certificate policy.
func normalize(src M) M {
	t := strings.ToLower(str(src["type"]))
	host := strings.Trim(str(src["server"]), "[]")
	port := num(src["server_port"])
	if !hostOK(host) || port < 1 || port > 65535 {
		return nil
	}
	if src["transport"] != nil && obj(src["transport"]) == nil {
		return nil
	}
	if src["tls"] != nil && obj(src["tls"]) == nil {
		return nil
	}
	o := M{"type": t, "server": host, "server_port": port}
	copyText := func(keys ...string) {
		for _, k := range keys {
			put(o, k, str(src[k]))
		}
	}
	switch t {
	case "hysteria":
		copyText("auth_str", "auth", "obfs")
		for _, k := range []string{"up_mbps", "down_mbps"} {
			if num(src[k]) > 0 {
				o[k] = num(src[k])
			}
		}
	case "ssh":
		if len(words(src["host_key"])) == 0 {
			return nil
		}
		copyText("user", "password", "private_key", "private_key_passphrase")
		o["host_key"] = words(src["host_key"])
	case "snell":
		if str(src["psk"]) == "" {
			return nil
		}
		copyText("psk", "obfs_mode", "obfs_host")
		o["version"] = num(src["version"])
	case "shadowtls":
		copyText("password")
		o["version"] = num(src["version"])
	case "shadowsocks":
		if str(src["method"]) == "" || str(src["password"]) == "" {
			return nil
		}
		if plugin := str(src["plugin"]); plugin != "" {
			if plugin != "obfs-local" && plugin != "v2ray-plugin" {
				return nil
			}
			copyText("plugin", "plugin_opts")
		}
		copyText("method", "password")
	case "vless", "vmess", "tuic":
		if str(src["uuid"]) == "" {
			return nil
		}
		copyText("uuid")
		switch t {
		case "vless":
			copyText("flow")
		case "vmess":
			copyText("security")
			if a := num(src["alter_id"]); a > 0 {
				o["alter_id"] = a
			}
		case "tuic":
			copyText("password", "congestion_control", "udp_relay_mode")
		}
		if t != "tuic" {
			copyText("packet_encoding")
		}
	case "trojan", "hysteria2", "anytls":
		if str(src["password"]) == "" {
			return nil
		}
		copyText("password")
		if t == "hysteria2" {
			if ob := obj(src["obfs"]); len(ob) != 0 {
				if str(ob["type"]) != "salamander" || str(ob["password"]) == "" {
					return nil
				}
				o["obfs"] = M{"type": "salamander", "password": str(ob["password"])}
			}
		}
	case "socks", "http":
		copyText("username", "password")
		if t == "socks" {
			copyText("version")
		}
	default:
		return nil
	}
	tls := obj(src["tls"])
	if truth(tls["insecure"]) || truth(tls["disable_sni"]) || tls["certificate"] != nil || tls["certificate_path"] != nil || tls["certificate_public_key_sha256"] != nil {
		return nil
	}
	if truth(tls["enabled"]) {
		if t == "socks" || t == "shadowsocks" {
			return nil
		}
		v := M{"enabled": true}
		put(v, "server_name", str(tls["server_name"]))
		if a := words(tls["alpn"]); len(a) > 0 {
			v["alpn"] = a
		}
		if u := obj(tls["utls"]); truth(u["enabled"]) {
			v["utls"] = M{"enabled": true, "fingerprint": first(str(u["fingerprint"]), "chrome")}
		}
		if re := obj(tls["reality"]); truth(re["enabled"]) {
			if str(re["public_key"]) == "" {
				return nil
			}
			v["reality"] = M{"enabled": true, "public_key": str(re["public_key"]), "short_id": str(re["short_id"])}
			if v["utls"] == nil {
				v["utls"] = M{"enabled": true, "fingerprint": "chrome"}
			}
		}
		o["tls"] = v
	} else if t == "tuic" || t == "hysteria" || t == "hysteria2" || t == "anytls" || t == "shadowtls" {
		return nil
	}
	if tr := obj(src["transport"]); tr != nil {
		if t != "vless" && t != "vmess" && t != "trojan" {
			return nil
		}
		kind := str(tr["type"])
		v := M{"type": kind}
		switch kind {
		case "ws", "httpupgrade", "http":
			put(v, "path", str(tr["path"]))
			hosts := words(tr["host"])
			if len(hosts) > 0 {
				if kind == "http" {
					v["host"] = hosts
				} else if kind == "httpupgrade" {
					v["host"] = hosts[0]
				}
			}
			headers := obj(tr["headers"])
			h := first(str(headers["Host"]), str(headers["host"]))
			if h != "" && !strings.ContainsAny(h, "\r\n") {
				v["headers"] = M{"Host": h}
			}
			if kind == "ws" && num(tr["max_early_data"]) > 0 {
				v["max_early_data"] = num(tr["max_early_data"])
				put(v, "early_data_header_name", str(tr["early_data_header_name"]))
			}
		case "grpc":
			put(v, "service_name", str(tr["service_name"]))
		case "quic":
		default:
			return nil
		}
		o["transport"] = v
	}
	return o
}

func link(s string) M {
	if len(s) > 65536 || s == "" {
		return nil
	}
	schema, body, ok := strings.Cut(s, "://")
	if !ok {
		return nil
	}
	t := strings.ToLower(schema)
	if t == "ss" {
		return shadowsocks(body)
	}
	if t == "wg" || t == "wireguard" {
		return wgLink(s)
	}
	if t == "vmess" && !strings.Contains(body, "@") {
		var o M
		if json.Unmarshal([]byte(decode(strings.SplitN(body, "#", 2)[0])), &o) != nil {
			return nil
		}
		return vmess(o)
	}
	u, e := url.Parse(s)
	if e != nil || u.Hostname() == "" {
		return nil
	}
	if u.User == nil && (t == "https" || t == "http") && u.Port() == "" {
		return nil
	}
	q := u.Query()
	id := u.User.Username()
	pass, hasPass := u.User.Password()
	p := u.Port()
	mode := q.Get("security")
	m := M{"server": u.Hostname(), "tag": u.Fragment}
	switch t {
	case "vless", "vmess":
		if x := q.Get("encryption"); t == "vless" && x != "" && x != "none" {
			return nil
		}
		m["uuid"] = id
		m["flow"] = q.Get("flow")
		if t == "vmess" {
			m["security"] = first(q.Get("encryption"), "auto")
		}
	case "ssh":
		m["user"] = id
		m["password"] = pass
		p = first(p, "22")
		m["host_key"] = q.Get("host_key")
	case "snell":
		m["psk"] = id
		m["version"] = first(q.Get("version"), "4")
		m["obfs_mode"] = q.Get("obfs")
		m["obfs_host"] = q.Get("obfs-host")
	case "shadowtls":
		mode = "tls"
		m["password"] = id
		m["version"] = first(q.Get("version"), "3")
	case "hysteria", "hy":
		t = "hysteria"
		mode = "tls"
		p = first(p, "443")
		m["auth_str"] = first(q.Get("auth"), id)
		m["up_mbps"] = first(q.Get("upmbps"), q.Get("up"))
		m["down_mbps"] = first(q.Get("downmbps"), q.Get("down"))
		m["obfs"] = q.Get("obfsParam")
	case "trojan", "anytls", "hysteria2", "hy2":
		if t == "hy2" {
			t = "hysteria2"
		}
		if hasPass {
			id += ":" + pass
		}
		m["password"] = id
		mode = first(mode, "tls")
		p = first(p, "443")
		if q.Get("obfs") != "" {
			m["obfs"] = M{"type": q.Get("obfs"), "password": q.Get("obfs-password")}
		}
	case "tuic":
		m["uuid"] = id
		m["password"] = pass
		mode = "tls"
		p = first(p, "443")
		m["congestion_control"] = q.Get("congestion_control")
	case "socks", "socks5", "socks4", "socks4a", "http", "https":
		if t == "https" {
			mode = "tls"
			p = first(p, "443")
			t = "http"
		}
		if strings.HasPrefix(t, "socks") {
			m["version"] = first(strings.TrimPrefix(t, "socks"), "5")
			t = "socks"
		}
		m["username"] = id
		m["password"] = pass
	default:
		return nil
	}
	m["type"] = t
	m["server_port"] = p
	if truth(q.Get("insecure")) || truth(q.Get("allowInsecure")) || truth(q.Get("skip-cert-verify")) {
		return nil
	}
	if mode != "" && mode != "none" && mode != "tls" && mode != "reality" {
		return nil
	}
	if mode == "tls" || mode == "reality" {
		setTLS(m, first(q.Get("sni"), q.Get("peer"), q.Get("serverName")), q.Get("fp"), q.Get("alpn"), mode == "reality", q.Get("pbk"), q.Get("sid"))
	}
	if t == "vless" || t == "vmess" || t == "trojan" {
		transport(m, q.Get("type"), q.Get("host"), q.Get("path"), first(q.Get("serviceName"), q.Get("service_name")))
	}
	return m
}
func setTLS(m M, sni, fp string, alpn any, reality bool, pub, sid string) {
	v := M{"enabled": true, "server_name": sni, "alpn": alpn}
	if fp != "" && fp != "none" {
		v["utls"] = M{"enabled": true, "fingerprint": fp}
	}
	if reality {
		v["reality"] = M{"enabled": true, "public_key": pub, "short_id": sid}
	}
	m["tls"] = v
}
func transport(m M, t, h, p, service string) {
	switch t {
	case "", "tcp", "raw", "none":
		return
	case "websocket":
		t = "ws"
	case "h2":
		t = "http"
	}
	tr := M{"type": t, "host": h, "path": p, "service_name": service}
	if t == "ws" {
		tr["headers"] = M{"Host": h}
	}
	m["transport"] = tr
}
func shadowsocks(b string) M {
	b, tag, _ := strings.Cut(b, "#")
	tag, _ = url.PathUnescape(tag)
	b, query, _ := strings.Cut(b, "?")
	q, _ := url.ParseQuery(query)
	plugin, opts, _ := strings.Cut(q.Get("plugin"), ";")
	if plugin == "simple-obfs" {
		plugin = "obfs-local"
	}
	b = strings.TrimSuffix(b, "/")
	if !strings.Contains(b, "@") {
		b = decode(b)
	}
	at := strings.LastIndex(b, "@")
	if at < 0 {
		return nil
	}
	host, port, e := net.SplitHostPort(b[at+1:])
	if e != nil {
		return nil
	}
	creds := b[:at]
	if !strings.Contains(creds, ":") {
		creds, _ = url.PathUnescape(creds)
		creds = decode(creds)
	} else {
		creds, _ = url.PathUnescape(creds)
	}
	cipher, pw, ok := strings.Cut(creds, ":")
	if !ok {
		return nil
	}
	return M{"type": "shadowsocks", "tag": tag, "server": host, "server_port": port, "method": cipher, "password": pw, "plugin": plugin, "plugin_opts": opts}
}
