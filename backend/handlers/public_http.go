package handlers

import (
	"context"
	"fmt"
	"net"
	"net/http"
	"net/netip"
	"time"
)

// URL transfers must never use a proxy or connect to private/reserved networks.
// Resolve and validate addresses at dial time so DNS changes cannot bypass the check.
func publicTransferClient() *http.Client {
	dialer := &net.Dialer{Timeout: 15 * time.Second, KeepAlive: 30 * time.Second}
	transport := &http.Transport{
		Proxy: nil,
		DialContext: func(ctx context.Context, network, address string) (net.Conn, error) {
			host, port, err := net.SplitHostPort(address)
			if err != nil {
				return nil, err
			}
			addresses, err := net.DefaultResolver.LookupNetIP(ctx, "ip", host)
			if err != nil {
				return nil, err
			}
			if len(addresses) == 0 {
				return nil, fmt.Errorf("no address for host")
			}
			for _, ip := range addresses {
				if !isPublicTransferIP(ip) {
					return nil, fmt.Errorf("transfer destination is not public")
				}
			}
			var lastErr error
			for _, ip := range addresses {
				var conn net.Conn
				conn, lastErr = dialer.DialContext(ctx, network, net.JoinHostPort(ip.String(), port))
				if lastErr == nil {
					return conn, nil
				}
			}
			return nil, lastErr
		},
		TLSHandshakeTimeout:   15 * time.Second,
		ResponseHeaderTimeout: 30 * time.Second,
		IdleConnTimeout:       30 * time.Second,
	}
	return &http.Client{Transport: transport, CheckRedirect: func(req *http.Request, via []*http.Request) error {
		if len(via) >= 10 {
			return fmt.Errorf("too many redirects")
		}
		if req.URL.Scheme != "http" && req.URL.Scheme != "https" {
			return fmt.Errorf("unsupported redirect scheme")
		}
		if req.URL.User != nil || req.URL.Hostname() == "" {
			return fmt.Errorf("invalid redirect destination")
		}
		return nil
	}}
}

var reservedTransferNetworks = func() []netip.Prefix {
	var result []netip.Prefix
	for _, value := range []string{"0.0.0.0/8", "100.64.0.0/10", "192.0.0.0/24", "192.0.2.0/24", "198.18.0.0/15", "198.51.100.0/24", "203.0.113.0/24", "240.0.0.0/4", "64:ff9b::/96", "64:ff9b:1::/48", "2001::/32", "2001:db8::/32", "2002::/16"} {
		result = append(result, netip.MustParsePrefix(value))
	}
	return result
}()

func isPublicTransferIP(ip netip.Addr) bool {
	ip = ip.Unmap()
	if !ip.IsValid() || !ip.IsGlobalUnicast() || ip.IsPrivate() || ip.IsLinkLocalUnicast() {
		return false
	}
	for _, prefix := range reservedTransferNetworks {
		if prefix.Contains(ip) {
			return false
		}
	}
	return true
}
