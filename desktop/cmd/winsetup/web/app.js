(function () {
  "use strict";

  var api = window.mygo;
  var state = {
    mode: "install",
    info: null,
    clearData: false,
    steps: [],
    progress: 0
  };

  var $ = function (id) { return document.getElementById(id); };

  var screens = ["screen-welcome", "screen-confirm", "screen-progress", "screen-done", "screen-error"];

  function showScreen(id) {
    screens.forEach(function (name) {
      $(name).classList.toggle("active", name === id);
    });
  }

  function setButtonsDisabled(disabled) {
    ["install-btn", "cancel-btn", "browse-btn", "uninstall-btn", "uninstall-cancel-btn"].forEach(function (id) {
      var el = $(id);
      if (el) el.disabled = disabled;
    });
    $("install-dir").disabled = disabled;
  }

  function setBusy(disabled) {
    setButtonsDisabled(disabled);
    $("chk-desktop").disabled = disabled;
    $("chk-startmenu").disabled = disabled;
    $("chk-cleardata").disabled = disabled;
  }

  function call(method) {
    var args = Array.prototype.slice.call(arguments, 1);
    if (!api || typeof api.call !== "function") {
      return Promise.reject(new Error("安装界面未连接到后台服务"));
    }
    return api.call.apply(api, [method].concat(args));
  }

  function quit() {
    try {
      call("Setup.Quit").catch(function () {});
    } catch (e) {
      window.close();
    }
  }

  function iconDone() {
    return '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M5 12.5l4.2 4.2L19 7" fill="none" stroke="currentColor" stroke-width="2.6" stroke-linecap="round" stroke-linejoin="round"/></svg>';
  }

  function iconCross() {
    return '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M7 7l10 10M17 7L7 17" fill="none" stroke="currentColor" stroke-width="2.6" stroke-linecap="round"/></svg>';
  }

  function stepList() {
    if (state.mode === "install") {
      return ["准备安装目录", "关闭正在运行的程序", "写入程序文件", "写入卸载程序", "创建快捷方式", "注册应用信息"];
    }
    var steps = ["关闭正在运行的程序", "移除快捷方式", "移除注册信息", "删除程序文件"];
    if (state.clearData) steps.push("清理应用数据");
    return steps;
  }

  function renderSteps() {
    var list = $("steps-list");
    list.innerHTML = "";
    state.steps.forEach(function (item, index) {
      var li = document.createElement("li");
      li.className = "step step--" + item.state;
      var icon = document.createElement("span");
      icon.className = "step__icon";
      if (item.state === "done") {
        icon.innerHTML = iconDone();
      } else if (item.state === "failed") {
        icon.innerHTML = iconCross();
      }
      var text = document.createElement("span");
      text.textContent = item.name;
      li.appendChild(icon);
      li.appendChild(text);
      list.appendChild(li);
    });
  }

  function resetProgress() {
    state.progress = 0;
    state.steps = stepList().map(function (name) {
      return { name: name, state: "pending" };
    });
    $("progress-fill").style.width = "0%";
    $("progress-percent").textContent = "0%";
    $("progress-status").textContent = state.mode === "install" ? "准备安装…" : "准备卸载…";
    renderSteps();
  }

  function onProgress(p) {
    if (!p || typeof p.index !== "number") return;
    var item = state.steps[p.index];
    if (!item) {
      item = { name: p.step, state: p.state };
      state.steps[p.index] = item;
    }
    if (p.step) item.name = p.step;
    item.state = p.state || item.state;
    if (p.state === "active" || p.state === "done" || p.state === "failed") {
      if (p.message) $("progress-status").textContent = p.message;
    }
    var fraction = Math.max(0, Math.min(1, Number(p.fraction) || 0));
    state.progress = Math.max(state.progress, fraction);
    var percent = Math.round(state.progress * 100);
    $("progress-fill").style.width = percent + "%";
    $("progress-percent").textContent = percent + "%";
    renderSteps();
  }

  function showError(message, retryScreen) {
    $("error-title").textContent = state.mode === "install" ? "安装未完成" : "卸载未完成";
    $("error-lead").textContent = state.mode === "install"
      ? "安装过程中遇到问题，你可以返回修改选项后重试，或关闭安装程序。"
      : "卸载过程中遇到问题，你可以返回重试，或关闭卸载程序。";
    $("error-message").textContent = message || "未知错误";
    $("error-retry-btn").dataset.retry = retryScreen;
    showScreen("screen-error");
  }

  // ---------------- 安装流程 ----------------

  function setupInstall(info) {
    state.mode = "install";
    document.title = "Brandy 安装程序";
    $("side-role").textContent = "桌面端安装程序";
    $("side-version").textContent = "版本 " + (info.version || "1.0.0");
    $("install-dir").value = info.defaultDir || "";
    if (info.existing) {
      var banner = $("existing-banner");
      var ver = info.existing.version ? " " + info.existing.version : "";
      banner.textContent = "检测到已安装的 Brandy" + ver + "（" + info.existing.dir + "），继续安装将覆盖更新现有版本。";
      banner.classList.remove("hidden");
    } else {
      $("existing-banner").classList.add("hidden");
    }
    showScreen("screen-welcome");
  }

  function validateInstallDir(dir) {
    if (!dir) return "请选择安装目录";
    if (!/^[a-zA-Z]:[\\/]/.test(dir) && !/^\\\\/.test(dir)) return "请输入完整的绝对路径";
    if (/^[a-zA-Z]:[\\/]?$/.test(dir)) return "不能直接安装到磁盘根目录";
    return "";
  }

  function startInstall() {
    var dir = $("install-dir").value.trim();
    var err = validateInstallDir(dir);
    if (err) {
      $("dir-error").textContent = err;
      $("dir-error").classList.remove("hidden");
      $("install-dir").focus();
      return;
    }
    $("dir-error").classList.add("hidden");

    state.clearData = false;
    $("progress-eyebrow").textContent = "安装到所有用户";
    $("progress-title").textContent = "正在安装 Brandy";
    resetProgress();
    setBusy(true);
    showScreen("screen-progress");

    call("Setup.Install", {
      dir: dir,
      desktopShortcut: $("chk-desktop").checked,
      startMenuShortcut: $("chk-startmenu").checked
    }).then(function (result) {
      setBusy(false);
      if (result) {
        showError(result, "screen-welcome");
        return;
      }
      showInstallDone(dir);
    }).catch(function (e) {
      setBusy(false);
      showError(e && e.message ? e.message : String(e), "screen-welcome");
    });
  }

  function showInstallDone(dir) {
    $("done-title").textContent = "Brandy 已安装完成";
    $("done-desc").textContent = "Brandy 已安装到这台电脑的所有用户，快捷方式已经就绪。";
    $("done-path-label").textContent = "安装目录";
    $("done-path").textContent = dir;
    $("done-path-card").classList.remove("hidden");
    $("launch-row").classList.remove("hidden");
    $("chk-launch").checked = true;
    showScreen("screen-done");
  }

  function finishInstall() {
    var launch = $("chk-launch").checked;
    var done = function () { quit(); };
    if (launch) {
      call("Setup.Launch").then(done).catch(done);
    } else {
      done();
    }
  }

  // ---------------- 卸载流程 ----------------

  function setupUninstall(info) {
    state.mode = "uninstall";
    document.title = "Brandy 卸载程序";
    $("side-role").textContent = "桌面端卸载程序";
    $("side-version").textContent = "版本 " + (info.version || "1.0.0");
    $("uninstall-dir").textContent = info.installDir || "—";
    showScreen("screen-confirm");
  }

  function startUninstall() {
    state.clearData = $("chk-cleardata").checked;
    $("progress-eyebrow").textContent = "卸载所有用户中的 Brandy";
    $("progress-title").textContent = "正在卸载 Brandy";
    resetProgress();
    setBusy(true);
    showScreen("screen-progress");

    call("Setup.Uninstall", { clearData: state.clearData }).then(function (result) {
      setBusy(false);
      if (result) {
        showError(result, "screen-confirm");
        return;
      }
      showUninstallDone();
    }).catch(function (e) {
      setBusy(false);
      showError(e && e.message ? e.message : String(e), "screen-confirm");
    });
  }

  function showUninstallDone() {
    $("done-title").textContent = "Brandy 已卸载完成";
    $("done-desc").textContent = state.clearData
      ? "程序文件、快捷方式与注册信息已移除，应用数据也已一并清理。"
      : "程序文件、快捷方式与注册信息已移除，本机应用数据已保留。";
    $("done-path-label").textContent = "卸载目录";
    $("done-path").textContent = state.info && state.info.installDir ? state.info.installDir : "";
    $("done-path-card").classList.remove("hidden");
    $("launch-row").classList.add("hidden");
    showScreen("screen-done");
  }

  // ---------------- 事件绑定与初始化 ----------------

  function bind() {
    $("browse-btn").addEventListener("click", function () {
      call("Setup.BrowseDir", $("install-dir").value).then(function (picked) {
        if (picked) {
          $("install-dir").value = picked;
          $("dir-error").classList.add("hidden");
        }
      }).catch(function () {});
    });

    $("install-dir").addEventListener("input", function () {
      $("dir-error").classList.add("hidden");
    });

    $("install-btn").addEventListener("click", startInstall);
    $("cancel-btn").addEventListener("click", quit);

    $("uninstall-btn").addEventListener("click", startUninstall);
    $("uninstall-cancel-btn").addEventListener("click", quit);

    $("finish-btn").addEventListener("click", function () {
      if (state.mode === "install") {
        finishInstall();
      } else {
        quit();
      }
    });

    $("error-close-btn").addEventListener("click", quit);
    $("error-retry-btn").addEventListener("click", function () {
      showScreen(this.dataset.retry || (state.mode === "install" ? "screen-welcome" : "screen-confirm"));
    });
  }

  function init() {
    bind();
    if (api && typeof api.on === "function") {
      api.on("setup-progress", onProgress);
    }
    call("Setup.Info").then(function (info) {
      state.info = info;
      if (info.mode === "uninstall") {
        setupUninstall(info);
      } else {
        setupInstall(info);
      }
    }).catch(function (e) {
      state.mode = "install";
      showError("无法读取安装信息：" + (e && e.message ? e.message : String(e)), "screen-welcome");
    });
  }

  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", init, { once: true });
  } else {
    init();
  }
})();
