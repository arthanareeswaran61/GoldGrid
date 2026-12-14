/*
 * Gold Grid — order automation injected into the iFOREX web platform.
 * Talks to the Android app through window.GoldGridAndroid.
 * Element ids/labels were read from trader.iforex.com/webpl4 (Dec 2026).
 */
(function () {
  if (window.__gg && window.__gg.running) {
    try { window.GoldGridAndroid.fail("A run is already in progress."); } catch (e) {}
    return;
  }

  var A = window.GoldGridAndroid;
  var stopFlag = false;
  var resumeFn = null;

  function log(m) { try { A.log(String(m)); } catch (e) { console.log(m); } }
  function sleep(ms) { return new Promise(function (r) { setTimeout(r, ms); }); }
  function num(s) { return parseFloat(String(s).replace(/,/g, "")); }
  function r2(x) { return Math.round(x * 100) / 100; }
  function same(a, b) { return Math.abs(a - b) < 0.006; }

  function visible(el) {
    if (!el) return false;
    var r = el.getBoundingClientRect();
    return r.width > 0 && r.height > 0 && getComputedStyle(el).visibility !== "hidden";
  }

  async function waitFor(fn, ms, what) {
    var t0 = Date.now();
    while (Date.now() - t0 < ms) {
      if (stopFlag) throw new Error("Stopped by user.");
      var v = null;
      try { v = fn(); } catch (e) { v = null; }
      if (v) return v;
      await sleep(150);
    }
    throw new Error("Timed out waiting for " + what + ".");
  }

  function click(el) {
    el.scrollIntoView({ block: "center", inline: "center" });
    ["pointerdown", "mousedown", "pointerup", "mouseup"].forEach(function (t) {
      el.dispatchEvent(new MouseEvent(t, { bubbles: true, cancelable: true, view: window }));
    });
    el.click();
  }

  function setVal(input, v) {
    input.focus();
    var setter = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, "value").set;
    setter.call(input, String(v));
    input.dispatchEvent(new Event("input", { bubbles: true }));
    input.dispatchEvent(new Event("change", { bubbles: true }));
    input.blur();
  }

  function smallest(list) {
    return list.sort(function (a, b) { return a.innerText.length - b.innerText.length; })[0] || null;
  }

  function buttonByText(re) {
    var list = Array.prototype.filter.call(document.querySelectorAll("button"), function (b) {
      return visible(b) && re.test((b.innerText || "").trim());
    });
    return list[0] || null;
  }

  // iFOREX can have the same id twice (side panel + Gold trade window); use the visible one.
  function byId(id) {
    var list = document.querySelectorAll('[id="' + id + '"]');
    for (var i = 0; i < list.length; i++) if (visible(list[i])) return list[i];
    return list[0] || null;
  }

  // The order form: the box around the New Deal / Limit Order / Alert tabs
  // that also holds the "Amount in Ounces" field. Works on either tab, in the
  // side panel or in the Gold trade window.
  function ticket() {
    var el = byId("btnNewLimit");
    if (!el || !visible(el)) return null;
    while (el && !/Amount in/.test(el.innerText || "")) el = el.parentElement;
    return el;
  }

  function prices() {
    var t = ticket();
    var m = t && t.innerText.match(/SELL\s+([\d,]+\.\d+)\s+BUY\s+([\d,]+\.\d+)/);
    return m ? { sell: num(m[1]), buy: num(m[2]) } : null;
  }

  function inputNearLabel(root, re) {
    var labels = Array.prototype.filter.call(root.querySelectorAll("label"), function (l) {
      return visible(l) && re.test(l.innerText || "");
    });
    for (var i = 0; i < labels.length; i++) {
      var el = labels[i];
      while (el && el !== root.parentElement) {
        var inp = el.querySelector("input[type=text], input:not([type])");
        if (inp && visible(inp)) return inp;
        el = el.parentElement;
      }
    }
    return null;
  }

  function rateLabel() {
    return Array.prototype.filter.call(document.querySelectorAll("label"), function (l) {
      return visible(l) && /at Rate/.test(l.innerText || "");
    })[0] || null;
  }

  function lastNum(s) {
    var m = String(s || "").match(/[\d,]+\.?\d*/g);
    return m ? num(m[m.length - 1]) : NaN;
  }

  // The SELL / BUY price tile in the ticket (deepest element whose text is "SELL 3724.62").
  function sideTile(side) {
    var t = ticket();
    if (!t) return null;
    var re = new RegExp("^" + side + "\\s+[\\d,]+\\.\\d+$");
    var c = Array.prototype.filter.call(t.querySelectorAll("label, button, div, span"), function (e) {
      return visible(e) && re.test((e.innerText || "").trim());
    });
    for (var i = 0; i < c.length; i++) {
      var inner = false;
      for (var j = 0; j < c.length; j++) if (i !== j && c[i].contains(c[j])) { inner = true; break; }
      if (!inner) return c[i];
    }
    return null;
  }

  function successDialog() {
    var list = Array.prototype.filter.call(document.querySelectorAll("div, section, [role=dialog]"), function (e) {
      return visible(e) && /added successfully/.test(e.innerText || "") && /TP Level/.test(e.innerText || "");
    });
    return smallest(list);
  }

  // "Gold" in the watchlist: the top-most "Gold" label on the page, never one
  // inside the order form or the Limit Orders / Open Deals list at the bottom.
  function watchlistGold(exclude) {
    var tabs = Array.prototype.filter.call(document.querySelectorAll("*"), function (e) {
      return e.children.length === 0 && visible(e) && /^(Open Deals|Limit Orders(\s*\(\d+\))?)$/.test((e.innerText || "").trim());
    });
    var listTop = tabs.length ? Math.min.apply(null, tabs.map(function (e) { return e.getBoundingClientRect().top; })) : Infinity;
    var c = Array.prototype.filter.call(document.querySelectorAll("*"), function (e) {
      return e.children.length === 0 && visible(e) && (e.innerText || "").trim() === "Gold" &&
        !(exclude && exclude.contains(e)) && e.getBoundingClientRect().top < listTop;
    });
    c.sort(function (a, b) { return a.getBoundingClientRect().top - b.getBoundingClientRect().top; });
    return c[0] || null;
  }

  async function closeLeftoverPopup() {
    var ok = buttonByText(/^OK$/);
    if (ok && successDialog()) { click(ok); await sleep(500); }
  }

  async function openGold() {
    var t = ticket();
    // Already on Gold? (the form shows "Gold" as its title, or "Buy Gold" on New Deal)
    if (t && /(^|\n)\s*Gold\s*(\n|$)|Buy Gold|Sell Gold/.test(t.innerText || "")) return;
    var leaf = watchlistGold(t);
    if (!leaf) throw new Error("Gold is not in the visible watchlist. Open the Gold instrument once, then press Start again.");
    click(leaf);
    await waitFor(function () {
      var tt = ticket();
      return tt && /(^|\n)\s*Gold\s*(\n|$)|Buy Gold|Sell Gold/.test(tt.innerText || "");
    }, 8000, "Gold to open in the order ticket");
  }

  // Make sure the order form (ticket) is showing. iFOREX only shows it once an
  // instrument is picked, so try tapping Gold in the watchlist, then the
  // "Click to open a new deal" link.
  async function openTicket() {
    var ready = function () { var t = ticket(); return t && visible(t) ? t : null; };
    if (ready()) return ready();
    await sleep(1500);                       // page may still be settling after load
    if (ready()) return ready();

    var goldLeaf = watchlistGold(null);
    if (goldLeaf) {
      log("Opening Gold from the watchlist…");
      click(goldLeaf);
      var t1 = await waitFor(ready, 6000, "order form").catch(function () { return null; });
      if (t1) return t1;
    }
    var link = Array.prototype.filter.call(document.querySelectorAll("a, button, span, div"), function (e) {
      return visible(e) && /^Click to open a new deal$/i.test((e.innerText || "").trim());
    })[0];
    if (link) {
      log("Opening a new deal form…");
      click(link);
      var t2 = await waitFor(ready, 6000, "order form").catch(function () { return null; });
      if (t2) return t2;
    }
    return null;
  }

  async function setSlTp(btnId, value, kind, side) {
    click(byId(btnId));
    var inp = await waitFor(function () { return inputNearLabel(document.body, /at Rate/); }, 6000, kind + " box");
    // A buy position closes by selling and vice versa, so the popup must say the opposite side.
    var expect = side === "BUY" ? /Sell at Rate/ : /Buy at Rate/;
    var lab = rateLabel();
    if (!lab || !expect.test(lab.innerText)) {
      throw new Error("Safety check: the order form is not on " + side + ". Stopped before submitting.");
    }
    setVal(inp, value.toFixed(2));
    await sleep(300);
    var btn = await waitFor(function () { return buttonByText(new RegExp("^Submit " + kind + "$")); }, 4000, "Submit " + kind + " button");
    click(btn);
    await waitFor(function () { return !rateLabel(); }, 5000, kind + " popup to close");
  }

  function plan(cfg, p) {
    var out = [];
    // "breakout": buy entries ABOVE the price going up, sell entries BELOW going down.
    // "range":    buy entries below the price going down, sell entries above going up.
    var breakout = cfg.style !== "range";
    var firstBuy = breakout ? Math.ceil(p.buy + cfg.firstOffset) : Math.floor(p.buy - cfg.firstOffset);
    var firstSell = breakout ? Math.floor(p.sell - cfg.firstOffset) : Math.ceil(p.sell + cfg.firstOffset);
    var dir = breakout ? 1 : -1;
    for (var i = 0; i < cfg.perSide; i++) {
      var b = r2(firstBuy + dir * i * cfg.gap);
      out.push({ side: "BUY", entry: b, sl: r2(b - cfg.sl), tp: r2(b + cfg.tp) });
    }
    for (var k = 0; k < cfg.perSide; k++) {
      var s = r2(firstSell - dir * k * cfg.gap);
      out.push({ side: "SELL", entry: s, sl: r2(s + cfg.sl), tp: r2(s - cfg.tp) });
    }
    return out;
  }

  function describe(o, cfg) {
    return o.side + " " + cfg.amount + " oz @ " + o.entry.toFixed(2) +
      "  SL " + o.sl.toFixed(2) + "  TP " + o.tp.toFixed(2);
  }

  // iFOREX closes the order form after each submitted order, so reopen it
  // (Gold, Limit Order tab) before every order.
  async function ensureLimitForm() {
    if (!(await openTicket())) throw new Error("The order form closed and could not be reopened. Tap Gold in the watchlist and press Start again.");
    await openGold();
    var tab = byId("btnNewLimit");
    if (tab && !/active/.test(tab.className)) click(tab);
    await waitFor(function () { return visible(byId("jsLimitLevel")); }, 8000, "limit order form");
    await sleep(300);
  }

  async function fillOrder(o, cfg) {
    await closeLeftoverPopup();
    await ensureLimitForm();
    var tile = sideTile(o.side);
    if (!tile) throw new Error("Could not find the " + o.side + " button in the order form.");
    click(tile);
    await sleep(500);

    var lvl = byId("jsLimitLevel");
    setVal(lvl, o.entry.toFixed(2));
    var amt = inputNearLabel(ticket(), /Amount in/);
    if (!amt) throw new Error("Could not find the Amount box.");
    setVal(amt, cfg.amount);
    await sleep(400);

    await setSlTp("sli-stop-loss", o.sl, "SL", o.side);
    await setSlTp("sli-take-profit", o.tp, "TP", o.side);
    await sleep(400);

    var gotEntry = num(byId("jsLimitLevel").value);
    if (!same(gotEntry, o.entry)) {
      throw new Error("iFOREX changed the entry " + o.entry.toFixed(2) + " to " + gotEntry.toFixed(2) +
        " (too close to market). Increase 'First order offset' and start again.");
    }
    if (Math.abs(num(amt.value) - cfg.amount) > 1e-6) throw new Error("The amount did not stay at " + cfg.amount + ".");
    var gotSl = lastNum(byId("sli-stop-loss").innerText);
    var gotTp = lastNum(byId("sli-take-profit").innerText);
    if (!same(gotSl, o.sl) || !same(gotTp, o.tp)) {
      throw new Error("SL/TP did not stick (form shows SL " + gotSl + ", TP " + gotTp + "). Stopped.");
    }
  }

  async function submitOrder(o) {
    click(byId("btnOrder"));
    var dlg = await waitFor(successDialog, 12000, "the 'Limit Order added' confirmation");
    var t = dlg.innerText;
    var side = (t.match(/\b(Buy|Sell)\s+[\d.]+\s+/i) || [])[1];
    var rate = (t.match(/Rate:\s*([\d,]+\.\d+)/) || [])[1];
    var sl = (t.match(/SL Level:\s*([\d,]+\.\d+)/) || [])[1];
    var tp = (t.match(/TP Level:\s*([\d,]+\.\d+)/) || [])[1];
    var ok = buttonByText(/^OK$/);
    if (ok) click(ok);
    await sleep(600);
    if (!side || side.toUpperCase() !== o.side || !same(num(rate), o.entry) ||
        !same(num(sl), o.sl) || !same(num(tp), o.tp)) {
      throw new Error("Confirmation did not match the plan. Platform shows: " +
        (side || "?") + " @ " + rate + " SL " + sl + " TP " + tp + ". Check the Limit Orders list.");
    }
  }

  function askConfirm(msg) {
    return new Promise(function (resolve) {
      resumeFn = resolve;
      A.confirmOrder(msg);
    });
  }

  async function run(cfg) {
    window.__gg.running = true;
    stopFlag = false;
    var placed = 0;
    try {
      var isDemo = /DEMO ACCOUNT/.test(document.body.innerText);
      log("Account on screen: " + (isDemo ? "DEMO" : "REAL"));
      if (cfg.mode === "demo" && !isDemo) {
        throw new Error("You chose DEMO, but the platform is on a REAL account (no DEMO ACCOUNT badge). Switch to demo in iFOREX, or choose Real money in the app.");
      }
      if (cfg.mode === "real" && isDemo) {
        throw new Error("You chose REAL money, but the platform shows the DEMO ACCOUNT. Switch accounts in iFOREX, or choose Demo in the app.");
      }

      var desktop = await openTicket();
      if (!desktop) {
        var bodyText = document.body.innerText;
        var looksDesktop = /Open Deals/.test(bodyText) && /Limit Orders/.test(bodyText);
        throw new Error(looksDesktop
          ? "Could not open the Gold order form. Tap Gold in the watchlist once so the order form " +
            "appears on the right, then press Start again. (page width " + document.documentElement.clientWidth + ")"
          : "iFOREX is showing its mobile layout, which this app can't drive. " +
            "Make sure 'Desktop site' is ticked in Settings, press Reload, wait for the full " +
            "desktop platform (watchlist on the left, order form on the right), then press Start.");
      }

      await closeLeftoverPopup();
      await openGold();
      click(await waitFor(function () { return byId("btnNewLimit"); }, 8000, "Limit Order tab"));
      await waitFor(function () { return visible(byId("jsLimitLevel")); }, 8000, "limit order form");

      var p = await waitFor(prices, 8000, "Gold prices");
      log("Gold: SELL " + p.sell + "  BUY " + p.buy);
      var orders = plan(cfg, p);
      orders.forEach(function (o) { log("Plan: " + describe(o, cfg)); });

      for (var i = 0; i < orders.length; i++) {
        if (stopFlag) throw new Error("Stopped by user.");
        var o = orders[i];
        log("(" + (i + 1) + "/" + orders.length + ") filling " + describe(o, cfg));
        await fillOrder(o, cfg);
        if (cfg.dryRun) { log("Dry run: filled, NOT submitted."); await sleep(800); continue; }
        if (cfg.confirmEach) {
          var yes = await askConfirm((cfg.mode === "real" ? "REAL MONEY\n" : "Demo\n") + describe(o, cfg));
          if (stopFlag) throw new Error("Stopped by user.");
          if (!yes) { log("Skipped by you."); continue; }
        }
        await submitOrder(o);
        placed++;
        log("Placed: " + describe(o, cfg));
      }
      A.done(cfg.dryRun ? "Dry run finished: " + orders.length + " orders filled, none submitted."
                        : "Finished: " + placed + " order(s) placed.");
    } catch (e) {
      A.fail((e && e.message ? e.message : String(e)) + (placed ? " (" + placed + " order(s) were placed before this.)" : ""));
    } finally {
      window.__gg.running = false;
    }
  }

  window.__gg = {
    running: false,
    run: run,
    stop: function () { stopFlag = true; if (resumeFn) { var f = resumeFn; resumeFn = null; f(false); } },
    resume: function (v) { if (resumeFn) { var f = resumeFn; resumeFn = null; f(!!v); } },
    _plan: plan
  };
})();
