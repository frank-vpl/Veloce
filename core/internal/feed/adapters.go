// Adapters between app models and sing-box configuration.
package feed

import "strings"

func vmess(v M) M {
	if truth(v["allowInsecure"]) {
		return nil
	}
	m := M{"type": "vmess", "server": v["add"], "server_port": v["port"], "uuid": v["id"],
		"tag": v["ps"], "security": first(str(v["scy"]), "auto"), "alter_id": v["aid"]}
	h, p := str(v["host"]), str(v["path"])
	transport(m, str(v["net"]), h, p, strings.TrimPrefix(p, "/"))
	if str(v["tls"]) == "tls" {
		setTLS(m, first(str(v["sni"]), h), str(v["fp"]), v["alpn"], false, "", "")
	}
	return m
}
func clash(v M) M {
	if truth(v["skip-cert-verify"]) || str(v["plugin"]) != "" {
		return nil
	}
	t := strings.ToLower(str(v["type"]))
	if t == "wireguard" {
		return wgClash(v)
	}
	if t == "ss" {
		t = "shadowsocks"
	}
	if t == "socks5" {
		t = "socks"
	}
	if t == "hy2" {
		t = "hysteria2"
	}
	m := M{"type": t, "server": v["server"], "server_port": v["port"], "uuid": v["uuid"],
		"tag": v["name"], "username": v["username"], "password": v["password"], "flow": v["flow"],
		"method": v["cipher"], "alter_id": v["alterId"], "security": v["cipher"], "congestion_control": v["congestion-controller"]}
	if t == "snell" {
		m["version"] = v["version"]
		m["psk"] = v["psk"]
		m["obfs_mode"] = obj(v["obfs-opts"])["mode"]
		m["obfs_host"] = obj(v["obfs-opts"])["host"]
	}
	if t == "ssh" {
		m["user"] = v["username"]
		m["host_key"] = v["host-key"]
		m["private_key"] = v["private-key"]
	}
	if t == "hysteria" {
		m["auth_str"] = v["auth-str"]
		m["auth"] = v["auth"]
		m["up_mbps"] = v["up"]
		m["down_mbps"] = v["down"]
		m["obfs"] = v["obfs"]
	}
	if t == "hysteria2" && v["obfs"] != nil {
		m["obfs"] = M{"type": v["obfs"], "password": v["obfs-password"]}
	}
	re := obj(v["reality-opts"])
	if truth(v["tls"]) || t == "hysteria" || t == "trojan" || t == "tuic" || t == "anytls" || t == "hysteria2" || re != nil {
		setTLS(m, first(str(v["servername"]), str(v["sni"])), str(v["client-fingerprint"]), v["alpn"], re != nil, str(re["public-key"]), str(re["short-id"]))
	}
	opts := obj(v[str(v["network"])+"-opts"])
	h := obj(opts["headers"])
	host := first(str(h["Host"]), str(h["host"]), str(opts["host"]))
	if names := words(opts["host"]); len(names) > 0 {
		host = names[0]
	}
	transport(m, str(v["network"]), host, str(opts["path"]), str(opts["grpc-service-name"]))
	return m
}
func head(v any) M {
	xs := list(v)
	if len(xs) == 0 {
		return nil
	}
	return obj(xs[0])
}
func xray(v M) M {
	t := str(v["protocol"])
	settings := obj(v["settings"])
	ep := head(settings["vnext"])
	if ep == nil {
		ep = head(settings["servers"])
	}
	user := head(ep["users"])
	if user == nil {
		user = ep
	}
	m := M{"type": t, "tag": v["tag"], "server": ep["address"], "server_port": ep["port"], "uuid": user["id"],
		"flow": user["flow"], "security": user["security"], "alter_id": user["alterId"],
		"username": user["user"], "password": first(str(user["password"]), str(user["pass"])), "method": ep["method"]}
	stream := obj(v["streamSettings"])
	k, mode := str(stream["network"]), str(stream["security"])
	o := obj(stream[k+"Settings"])
	h := obj(o["headers"])
	transport(m, k, first(str(o["host"]), str(h["Host"])), str(o["path"]), str(o["serviceName"]))
	if mode == "tls" || mode == "reality" {
		tls := obj(stream[mode+"Settings"])
		if truth(tls["allowInsecure"]) {
			return nil
		}
		setTLS(m, str(tls["serverName"]), str(tls["fingerprint"]), tls["alpn"], mode == "reality", first(str(tls["publicKey"]), str(tls["password"])), str(tls["shortId"]))
	} else if mode != "" && mode != "none" {
		return nil
	}
	return m
}
