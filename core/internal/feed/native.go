// Native sing-box config import with safety filtering.
package feed

import (
	"crypto/sha256"
	"encoding/json"
	"errors"
	"fmt"
	"net"
	"strconv"
	"strings"
)

// _out, _endpoint and _config are internal envelopes, never accepted verbatim
// from subscription documents. A complete native document requires user review.
func IsEndpoint(t string) bool {
	switch t {
	case "wireguard", "tailscale", "openconnect", "openvpn-client", "ikev2-client", "sstp-client", "masque-client":
		return true
	}
	return false
}
func IsOutbound(t string) bool {
	switch t {
	case "socks", "http", "shadowsocks", "vmess", "trojan", "hysteria", "vless", "shadowtls", "tuic", "hysteria2", "anytls", "snell", "ssh", "naive", "tailcat":
		return true
	}
	return false
}
func safeTree(x any, depth int) bool {
	if depth > 40 {
		return false
	}
	switch v := x.(type) {
	case M:
		for k, value := range v {
			switch k {
			case "insecure", "disable_sni", "system", "allow_insecure", "skip-cert-verify":
				if truth(value) {
					return false
				}
			case "inbounds", "services", "experimental", "external_controller", "external_ui", "listen", "executable_path",
				"files", "command", "file_descriptor", "working_directory", "state_directory", "directory", "download_url",
				"platform", "rule_set_path", "private_key_path", "certificate_path", "client_key_path", "client_certificate_path":
				return false
			}
			if strings.HasSuffix(k, "_path") || strings.HasPrefix(k, "_") || !safeTree(value, depth+1) {
				return false
			}
		}
	case []any:
		for _, value := range v {
			if !safeTree(value, depth+1) {
				return false
			}
		}
	}
	return true
}
func Native(v M, kind, title string) (Node, error) {
	var zero Node
	fail := errors.New("invalid or unsupported native profile")
	if len(v) == 0 {
		return zero, fail
	}
	// Deep copy before removing metadata.
	b, err := json.Marshal(v)
	if err != nil || len(b) > MaxBytes {
		return zero, fail
	}
	var payload M
	if json.Unmarshal(b, &payload) != nil {
		return zero, fail
	}
	delete(payload, "$schema")
	t := str(payload["type"])
	host, port := str(payload["server"]), num(payload["server_port"])
	title = first(clean(title), clean(str(payload["tag"])), clean(host), t, "Native configuration")
	key := "_out"
	switch kind {
	case "config":
		t = "native"
		host = "Native profile"
		key = "_config"
		if title == "Native configuration" {
			title = "Native profile"
		}
		if len(list(payload["outbounds"]))+len(list(payload["endpoints"])) == 0 {
			return zero, fail
		}
		for _, i := range list(payload["inbounds"]) {
			if str(obj(i)["type"]) != "tun" {
				return zero, fail
			}
		}
		// Android controls the VPN interface, logs and the optional LAN listener.
		delete(payload, "inbounds")
		delete(payload, "log")
		if payload["services"] != nil || payload["experimental"] != nil || payload["network_namespaces"] != nil {
			return zero, fail
		}
		for _, s := range list(obj(payload["route"])["rule_set"]) {
			if str(obj(s)["type"]) != "inline" {
				return zero, fail
			}
		}
		for _, raw := range list(payload["outbounds"]) {
			ot := str(obj(raw)["type"])
			if !IsOutbound(ot) && ot != "selector" && ot != "urltest" && ot != "direct" && ot != "block" {
				return zero, fail
			}
		}
		for _, raw := range list(payload["endpoints"]) {
			if !IsEndpoint(str(obj(raw)["type"])) {
				return zero, fail
			}
		}
	case "endpoint":
		if !IsEndpoint(t) {
			return zero, fail
		}
		key = "_endpoint"
		delete(payload, "tag")
		if t == "wireguard" {
			if len(list(payload["peers"])) == 0 || str(payload["private_key"]) == "" {
				return zero, fail
			}
			peer := head(payload["peers"])
			host = str(peer["address"])
			port = num(peer["port"])
		}
	case "outbound":
		if !IsOutbound(t) {
			return zero, fail
		}
		delete(payload, "tag")
		if !hostOK(host) && t != "tailcat" && payload["realm"] == nil {
			return zero, fail
		}
		if (port < 1 || port > 65535) && payload["server_ports"] == nil && t != "tailcat" && payload["realm"] == nil {
			return zero, fail
		}
	default:
		return zero, fail
	}
	if !safeTree(payload, 0) {
		return zero, fail
	}
	wrapped := M{key: payload}
	raw, _ := json.Marshal(wrapped)
	return Node{ID: fmt.Sprintf("%x", sha256.Sum256(raw)), Name: title, Server: host, Port: port, Type: t, Out: wrapped}, nil
}

func logs(p Policy) M {
	if p.LogLevel == "off" {
		return M{"disabled": true}
	}
	return M{"level": first(p.LogLevel, "warn"), "timestamp": true}
}
func applyTransport(o M, p Policy) {
	t := str(o["type"])
	if p.Mux != "" && p.Mux != "off" && (t == "vless" || t == "vmess" || t == "trojan" || t == "shadowsocks") && str(o["flow"]) == "" {
		o["multiplex"] = M{"enabled": true, "protocol": p.Mux, "max_streams": p.MuxStreams, "padding": p.MuxPadding}
	}
	tls := obj(o["tls"])
	isTCP := t == "vless" || t == "vmess" || t == "trojan" || t == "http" || t == "anytls" || t == "shadowtls"
	if isTCP && str(obj(o["transport"])["type"]) != "quic" && truth(tls["enabled"]) && p.Fragment != "" && p.Fragment != "off" {
		delete(tls, "record_fragment")
		delete(tls, "fragment_fallback_delay")
		tls["fragment"] = p.Fragment
		if p.Fragment == "segment" {
			tls["fragment_fallback_delay"] = strconv.Itoa(p.FragmentDelay) + "ms"
		}
	}
}
func prepared(out M, p Policy) (M, bool, error) {
	raw := obj(out["_out"])
	endpoint := false
	if raw == nil {
		raw = obj(out["_endpoint"])
		endpoint = raw != nil
	}
	if raw == nil {
		raw = normalize(out)
	}
	if raw == nil {
		return nil, false, errors.New("invalid node")
	}
	b, err := json.Marshal(raw)
	if err != nil {
		return nil, false, err
	}
	var result M
	if err = json.Unmarshal(b, &result); err != nil {
		return nil, false, err
	}
	applyTransport(result, p)
	return result, endpoint, nil
}
func userInbounds(tun M, p Policy) ([]M, error) {
	a := []M{tun}
	if p.ShareLAN {
		ip := net.ParseIP(p.LANAddress)
		if ip == nil || ip.To4() == nil || !ip.IsPrivate() {
			return nil, errors.New("connect to a private LAN before sharing")
		}
		a = append(a, M{"type": "mixed", "tag": "lan-share", "listen": ip.String(), "listen_port": p.LANPort,
			"users": []M{{"username": "veloce", "password": p.LANPassword}}})
	}
	return a, nil
}
func fullConfig(src M, p Policy) (string, error) {
	doc := M{}
	for k, v := range src {
		doc[k] = v
	}
	tun := M{"type": "tun", "tag": "vpn-in", "mtu": p.MTU, "stack": p.Stack, "auto_route": true,
		"address": []string{"172.19.0.1/30", "fdfe:dcba:9876::1/126"}}
	in, e := userInbounds(tun, p)
	if e != nil {
		return "", e
	}
	doc["inbounds"] = in
	doc["log"] = logs(p)
	route := M{}
	for k, v := range obj(doc["route"]) {
		route[k] = v
	}
	route["auto_detect_interface"] = true
	doc["route"] = route
	if doc["dns"] == nil {
		remote, _ := DNSOptions(p.DNS)
		remote["tag"] = "veloce-resolver"
		tag := str(route["final"])
		if tag == "" {
			tag = str(head(doc["outbounds"])["tag"])
		}
		if tag == "" {
			tag = str(head(doc["endpoints"])["tag"])
		}
		if !p.DNSDirect && tag == "" {
			return "", errors.New("native profiles need a default tag or DNS configuration")
		}
		if !p.DNSDirect {
			remote["detour"] = tag
		}
		doc["dns"] = M{"servers": []M{remote, {"type": "udp", "tag": "veloce-bootstrap", "server": p.Bootstrap}}, "final": "veloce-resolver"}
		if route["default_domain_resolver"] == nil {
			route["default_domain_resolver"] = "veloce-bootstrap"
		}
	}
	rules := []any{M{"inbound": []string{"vpn-in"}, "port": 53, "action": "hijack-dns"}}
	route["rules"] = append(rules, list(route["rules"])...)
	data, err := json.Marshal(doc)
	return string(data), err
}

// ProbeConfig deliberately contains one proxy, no direct fallback and no TUN.
func ProbeConfig(src M, p Policy) (string, error) {
	if src["_config"] != nil {
		return "", errors.New("choose one server")
	}
	o, endpoint, e := prepared(src, p)
	if e != nil {
		return "", e
	}
	o["tag"] = "probe"
	doc := M{"log": M{"disabled": true},
		"dns":   M{"servers": []M{{"type": "udp", "server": p.Bootstrap, "tag": "bootstrap"}}, "final": "bootstrap"},
		"route": M{"default_domain_resolver": "bootstrap", "final": "probe"}}
	if endpoint {
		if str(o["type"]) != "wireguard" {
			return "", errors.New("persistent endpoint")
		}
		delete(o, "listen_port")
		doc["endpoints"] = []M{o}
	} else {
		doc["outbounds"] = []M{o}
	}
	raw, e := json.Marshal(doc)
	return string(raw), e
}
