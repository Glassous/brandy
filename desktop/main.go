package main

import (
	"log"
	"net/url"
	"os"
	"strings"

	"github.com/egoist/mygo"

	"github.com/Glassous/brandy/desktop/internal/windowcontrols"
)

const (
	appName       = "Brandy"
	defaultWebURL = "https://brandy.glassous.top"
)

func webURL() string {
	if v := strings.TrimSpace(os.Getenv("BRANDY_WEB_URL")); v != "" {
		return v
	}
	return defaultWebURL
}

func trustedOrigin(raw string) string {
	u, err := url.Parse(raw)
	if err != nil || u.Scheme == "" || u.Host == "" {
		return ""
	}
	return u.Scheme + "://" + u.Host
}

func main() {
	mygo.App.SetName(appName)

	if !mygo.App.RequestSingleInstanceLock() {
		return
	}

	transfer := newTransferBridge()
	picker := installPicker()
	transfer.onLogout = picker.reset
	defer transfer.close()
	mygo.BindAs("Transfer", transfer)
	offline, closeOffline := offlinePage()
	defer closeOffline()
	var win *mygo.Window
	mygo.App.OnSecondInstance(func(_ []string, _ string) {
		if win != nil && !win.IsDestroyed() {
			win.Restore()
			win.Show()
			win.Focus()
		}
	})

	mygo.App.WhenReady(func() {
		targetURL := webURL()
		page := mygo.PageOptions{
			PreloadScript: windowcontrols.Script + "\nwindow.__brandyFilePicker = 1;",
		}
		if origin := trustedOrigin(targetURL); origin != "" {
			page.TrustedOrigins = []string{origin}
		}
		if offline != "" {
			page.TrustedOrigins = append(page.TrustedOrigins, trustedOrigin(offline))
		}

		win = mygo.NewWindow(mygo.WindowOptions{
			Title:             appName,
			URL:               targetURL,
			Width:             1280,
			Height:            840,
			MinWidth:          960,
			MinHeight:         620,
			StateKey:          "main",
			TitleBarStyle:     mygo.TitleBarHidden,
			HideWindowButtons: true,
			BackgroundColor:   "light-dark(#f5f6fa, #0e1117)",
			Page:              page,
		})
		picker.mu.Lock()
		picker.main = win
		picker.mu.Unlock()
		win.Page().OnDidNavigate(func(string) { picker.reset() })
		if offline != "" {
			win.Page().OnDidFailLoad(func(_ *mygo.LoadError) {
				if !strings.HasPrefix(win.Page().URL(), offline) {
					_ = win.Page().LoadURL(offline)
				}
			})
		}
	})

	if err := mygo.App.Run(); err != nil {
		log.Fatal(err)
	}
}
