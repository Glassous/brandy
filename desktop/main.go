package main

import (
	"log"
	"net/url"
	"os"
	"strings"

	"github.com/egoist/mygo"
)

const (
	appName       = "Brandy"
	defaultWebURL = "https://brandy.glassous.top"
)

// windowControlsScript 注入到网页中：
//   - 在右上角悬浮最小化、最大化/还原、关闭三个按钮，不创建独立顶栏；
//   - 顶栏容器与按钮默认背景完全透明，容器 pointer-events: none，页面内容可穿透该区域；
//   - 三个按钮贴紧窗口上边缘与右边缘；
//   - 页面自带顶栏作为窗口拖动区域，按钮、链接、输入框等交互元素保持可点击。
const windowControlsScript = `(function () {
  'use strict';
  if (window.__brandyDesktopControlsInstalled) return;
  window.__brandyDesktopControlsInstalled = true;

  var win = window.mygo && window.mygo.window;

  var CSS = [
    '#brandy-wincontrols{position:fixed;top:0;right:0;z-index:2147483647;display:flex;flex-direction:row;align-items:stretch;margin:0;padding:0;gap:0;border:0;background:transparent;pointer-events:none;--app-region:no-drag;-webkit-app-region:no-drag;}',
    '#brandy-wincontrols .brandy-wincontrols__btn{pointer-events:auto;display:flex;align-items:center;justify-content:center;width:46px;height:32px;margin:0;padding:0;border:0;border-radius:0;background:transparent;color:var(--c-on-surface,#1b1b1f);opacity:.72;cursor:default;outline:none;-webkit-tap-highlight-color:transparent;user-select:none;-webkit-user-select:none;--app-region:no-drag;-webkit-app-region:no-drag;transition:background-color .12s ease,color .12s ease,opacity .12s ease;}',
    '#brandy-wincontrols .brandy-wincontrols__btn:hover{background-color:rgba(128,128,128,.16);opacity:1;}',
    '#brandy-wincontrols .brandy-wincontrols__btn:active{background-color:rgba(128,128,128,.26);opacity:1;}',
    '#brandy-wincontrols .brandy-wincontrols__btn--close:hover{background-color:#c42b1c;color:#fff;opacity:1;}',
    '#brandy-wincontrols .brandy-wincontrols__btn--close:active{background-color:#a3261a;color:#fff;opacity:1;}',
    '#brandy-wincontrols span{display:flex;align-items:center;justify-content:center;}',
    '#brandy-wincontrols svg{display:block;width:10px;height:10px;pointer-events:none;}',
    '#brandy-wincontrols .brandy-wincontrols__restore{display:none;}',
    '#brandy-wincontrols[data-maximized="true"] .brandy-wincontrols__maximize{display:none;}',
    '#brandy-wincontrols[data-maximized="true"] .brandy-wincontrols__restore{display:flex;}',
    '.pane__header,.disk-header,.sp-header,.tm-header,.ac-header,.pf-page-header,.cr-header,.auth-header{--app-region:drag;}'
  ].join('\n');

  var SVG_OPEN = '<svg viewBox="0 0 10 10" fill="none" stroke="currentColor" stroke-width="1" stroke-linecap="square" aria-hidden="true">';
  var ICON_MINIMIZE = SVG_OPEN + '<path d="M0 5h10"/></svg>';
  var ICON_MAXIMIZE = SVG_OPEN + '<rect x="0.5" y="0.5" width="9" height="9"/></svg>';
  var ICON_RESTORE = SVG_OPEN + '<path d="M2.5 2.5V0.5h7v7h-2"/><rect x="0.5" y="2.5" width="7" height="7"/></svg>';
  var ICON_CLOSE = SVG_OPEN + '<path d="M0.5 0.5l9 9M9.5 0.5l-9 9"/></svg>';

  function createButton(className, label, html) {
    var btn = document.createElement('button');
    btn.type = 'button';
    btn.className = 'brandy-wincontrols__btn ' + className;
    btn.setAttribute('aria-label', label);
    btn.title = label;
    btn.innerHTML = html;
    btn.addEventListener('mousedown', function (e) { e.stopPropagation(); });
    btn.addEventListener('dblclick', function (e) { e.stopPropagation(); });
    return btn;
  }

  function mount() {
    if (!document.body || document.getElementById('brandy-wincontrols')) return;

    if (!document.getElementById('brandy-wincontrols-style')) {
      var style = document.createElement('style');
      style.id = 'brandy-wincontrols-style';
      style.textContent = CSS;
      (document.head || document.documentElement).appendChild(style);
    }

    var bar = document.createElement('div');
    bar.id = 'brandy-wincontrols';
    bar.setAttribute('role', 'group');
    bar.setAttribute('aria-label', '窗口控制');
    bar.setAttribute('data-maximized', 'false');

    var minBtn = createButton('brandy-wincontrols__btn--minimize', '最小化', ICON_MINIMIZE);
    var maxBtn = createButton(
      'brandy-wincontrols__btn--maximize',
      '最大化',
      '<span class="brandy-wincontrols__maximize">' + ICON_MAXIMIZE + '</span>' +
      '<span class="brandy-wincontrols__restore">' + ICON_RESTORE + '</span>'
    );
    var closeBtn = createButton('brandy-wincontrols__btn--close', '关闭', ICON_CLOSE);

    minBtn.addEventListener('click', function (e) {
      e.stopPropagation();
      if (win) win.minimize();
    });
    maxBtn.addEventListener('click', function (e) {
      e.stopPropagation();
      if (win) {
        Promise.resolve(win.toggleMaximize()).then(refresh, refresh);
      }
    });
    closeBtn.addEventListener('click', function (e) {
      e.stopPropagation();
      if (win) win.close();
    });

    bar.appendChild(minBtn);
    bar.appendChild(maxBtn);
    bar.appendChild(closeBtn);
    document.body.appendChild(bar);

    function refresh() {
      if (!win || !win.isMaximized) return;
      Promise.resolve(win.isMaximized()).then(function (maximized) {
        var isMax = !!maximized;
        bar.setAttribute('data-maximized', isMax ? 'true' : 'false');
        maxBtn.setAttribute('aria-label', isMax ? '还原' : '最大化');
        maxBtn.title = isMax ? '还原' : '最大化';
      }).catch(function () {});
    }

    window.addEventListener('resize', refresh);
    document.addEventListener('visibilitychange', refresh);
    refresh();
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', mount, { once: true });
  } else {
    mount();
  }
})();`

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
			PreloadScript: windowControlsScript + "\nwindow.__brandyFilePicker = 1;",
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
