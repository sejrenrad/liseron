/*
 * Liseron reader runtime, injected into every chapter document.
 *
 * Paged mode lays the body out in CSS columns exactly one viewport wide. Pages follow the
 * finger while dragging and snap to the next/previous page once the drag passes 50px
 * (200 ms ease). At the first/last page of a chapter the whole page is pulled instead, and
 * releasing past the threshold slides it out (300 ms) before the app loads the neighbour
 * chapter. A plain tap is reported to the app, which shows/hides the menus.
 *
 * Positions are character offsets in the concatenated text nodes of <body> (script/style
 * excluded), which the app side computes identically.
 */
(function () {
  'use strict';

  var bridge = window.LPBridge;
  function send(type, data) {
    try { bridge.post(type, JSON.stringify(data || {})); } catch (e) { /* no bridge (debug) */ }
  }

  var SNAP = 50;          // px (= dp) a drag must travel to turn the page
  var PAGE_MS = 200;      // page snap animation
  var PULL_MS = 300;      // chapter change slide animation
  var SLOP = 8;

  var init = window.LP_INIT || {};
  var S = init.settings || { paged: true, marginH: 20, marginV: 20, textSize: 100, lineSpacing: 1.5 };
  var highlights = init.highlights || [];
  var se = null;
  var W = 0, H = 0, page = 0, pages = 1;
  var ready = false, started = false;
  var styleEl = null, idx = null;
  var lastStart = -1;
  // Offset kept across successive relayouts (settings, resize) so they don't drift backwards;
  // cleared as soon as the reader navigates.
  var anchor = -1;
  function relayoutAnchor() { if (anchor < 0) anchor = lastStart; return anchor; }

  // ---------------------------------------------------------------- styles

  function buildCss() {
    W = window.innerWidth; H = window.innerHeight;
    var mh = S.marginH, mv = S.marginV, r = [];
    r.push('html{-webkit-text-size-adjust:100%!important;text-size-adjust:100%!important;font-size:' + S.textSize + '%!important;}');
    r.push('html,body{background:' + S.bg + '!important;color:' + S.fg + '!important;}');
    if (S.forceColors) {
      r.push('body *{color:inherit!important;background-color:transparent!important;border-color:currentColor!important;}');
    }
    if (S.link) r.push('body a,body a *{color:' + S.link + '!important;}');
    if (S.font) r.push('body,body *:not(code):not(pre):not(kbd):not(samp):not(tt){font-family:' + S.font + '!important;}');
    r.push('body,body p,body div,body li,body blockquote,body span{line-height:' + S.lineSpacing + '!important;}');
    if (S.textAlign === 'justify') r.push('body p,body div,body li{text-align:justify!important;}');
    else if (S.textAlign === 'start') r.push('body p,body div,body li{text-align:start!important;}');
    if (S.hyphenate) r.push('body p,body li{-webkit-hyphens:auto;hyphens:auto;}');
    r.push('img,svg,video{max-width:100%!important;}img{height:auto;object-fit:contain;}pre{white-space:pre-wrap!important;}');
    r.push('::selection{background:rgba(66,133,244,.35);}');
    if (S.paged) {
      var cw = W - 2 * mh;
      r.push('html{width:' + W + 'px!important;height:' + H + 'px!important;overflow:hidden!important;margin:0!important;padding:0!important;touch-action:pan-y pinch-zoom;}');
      r.push('body{height:' + H + 'px!important;width:auto!important;max-width:none!important;min-height:0!important;' +
        'margin:0 ' + mh + 'px!important;padding:' + mv + 'px 0!important;box-sizing:border-box!important;overflow:visible!important;' +
        '-webkit-column-width:' + cw + 'px!important;column-width:' + cw + 'px!important;' +
        '-webkit-column-gap:' + (2 * mh) + 'px!important;column-gap:' + (2 * mh) + 'px!important;column-fill:auto!important;}');
      r.push('img,svg,video,table,figure{max-height:' + (H - 2 * mv) + 'px!important;break-inside:avoid;-webkit-column-break-inside:avoid;}');
    } else {
      r.push('html{overflow-x:hidden!important;}');
      r.push('body{margin:0!important;padding:' + mv + 'px ' + mh + 'px!important;max-width:none!important;box-sizing:border-box!important;}');
    }
    return r.join('\n');
  }

  function applyStyle() {
    if (!styleEl) {
      styleEl = document.createElement('style');
      styleEl.setAttribute('id', 'lp-style');
      (document.head || document.documentElement).appendChild(styleEl);
    }
    styleEl.textContent = buildCss();
  }

  // ---------------------------------------------------------------- text index

  function buildIndex() {
    var nodes = [], starts = [], parts = [], map = new Map(), total = 0;
    var body = document.body;
    if (body) {
      var w = document.createTreeWalker(body, NodeFilter.SHOW_TEXT, {
        acceptNode: function (n) {
          for (var p = n.parentNode; p && p !== body; p = p.parentNode) {
            var t = p.nodeName.toLowerCase();
            if (t === 'script' || t === 'style') return NodeFilter.FILTER_REJECT;
          }
          return NodeFilter.FILTER_ACCEPT;
        }
      });
      var n;
      while ((n = w.nextNode())) {
        map.set(n, nodes.length);
        nodes.push(n); starts.push(total); parts.push(n.data);
        total += n.data.length;
      }
    }
    return { nodes: nodes, starts: starts, map: map, total: total, text: parts.join(''), vis: null };
  }

  function index() { return idx || (idx = buildIndex()); }
  function invalidate() { idx = null; }

  function nodeAt(off) {
    var I = index();
    if (!I.nodes.length) return null;
    var lo = 0, hi = I.nodes.length - 1;
    while (lo < hi) {
      var mid = (lo + hi + 1) >> 1;
      if (I.starts[mid] <= off) lo = mid; else hi = mid - 1;
    }
    var node = I.nodes[lo];
    return { node: node, local: Math.max(0, Math.min(off - I.starts[lo], node.data.length)) };
  }

  /** Text offset of a DOM boundary point (selection endpoints, anchors). */
  function offsetOf(container, off) {
    var I = index();
    if (container.nodeType === 3 && I.map.has(container)) {
      return I.starts[I.map.get(container)] + Math.min(off, container.data.length);
    }
    var point = document.createRange();
    try { point.setStart(container, off); } catch (e) { return 0; }
    var lo = 0, hi = I.nodes.length, r = document.createRange();
    while (lo < hi) {
      var mid = (lo + hi) >> 1;
      r.selectNodeContents(I.nodes[mid]);
      if (point.compareBoundaryPoints(Range.START_TO_START, r) <= 0) hi = mid; else lo = mid + 1;
    }
    return lo < I.nodes.length ? I.starts[lo] : I.total;
  }

  function absEnd(rect) { return S.paged ? rect.right + se.scrollLeft : rect.bottom + se.scrollTop; }

  /** First text offset whose glyph ends after the absolute position pos (x when paged, y when scrolling). */
  function offsetFrom(pos) {
    var I = index();
    if (!I.nodes.length) return 0;
    if (!I.vis) {
      I.vis = [];
      for (var i = 0; i < I.nodes.length; i++) if (/\S/.test(I.nodes[i].data)) I.vis.push(i);
    }
    var cand = I.vis, r = document.createRange();
    function nodeEnd(k) {
      r.selectNodeContents(I.nodes[cand[k]]);
      var rs = r.getClientRects();
      return rs.length ? absEnd(rs[rs.length - 1]) : null;
    }
    var lo = 0, hi = cand.length;
    while (lo < hi) {
      var mid = (lo + hi) >> 1, k = mid, e = null;
      while (k < hi && (e = nodeEnd(k)) === null) k++;
      if (e === null) { hi = mid; continue; }
      if (e > pos + 0.5) hi = k; else lo = k + 1;
    }
    if (lo >= cand.length) return I.total;
    var node = I.nodes[cand[lo]], len = node.data.length;
    function charEnd(j) {
      r.setStart(node, j); r.setEnd(node, j + 1);
      var rs = r.getClientRects();
      return rs.length ? absEnd(rs[0]) : null;
    }
    var a = 0, b = len;
    while (a < b) {
      var m = (a + b) >> 1, j = m, e2 = null;
      while (j < b && (e2 = charEnd(j)) === null) j++;
      if (e2 === null) { b = m; continue; }
      if (e2 > pos + 0.5) b = j; else a = j + 1;
    }
    return I.starts[cand[lo]] + Math.min(a, len - 1);
  }

  function startOffset() { return S.paged ? offsetFrom(page * W) : offsetFrom(se.scrollTop + 1); }
  function endOffset() { return S.paged ? offsetFrom((page + 1) * W) : offsetFrom(se.scrollTop + H); }

  function rectAt(off) {
    var p = nodeAt(off);
    if (!p) return null;
    var node = p.node, local = p.local, r = document.createRange();
    if (node.data.length === 0) return node.parentElement ? node.parentElement.getBoundingClientRect() : null;
    if (local >= node.data.length) local = node.data.length - 1;
    r.setStart(node, local); r.setEnd(node, local + 1);
    var rs = r.getClientRects();
    if (rs.length) return rs[0];
    return node.parentElement ? node.parentElement.getBoundingClientRect() : null;
  }

  // ---------------------------------------------------------------- animation

  var anim = null;
  // Android's default AccelerateDecelerateInterpolator.
  function ease(t) { return Math.cos((t + 1) * Math.PI) / 2 + 0.5; }

  function animate(from, to, ms, apply, done) {
    finishAnimation();
    if (!S.animations || ms <= 0 || from === to) { apply(to); if (done) done(); return; }
    var a = { from: from, to: to, ms: ms, apply: apply, done: done, t0: 0, raf: 0 };
    anim = a;
    function step(ts) {
      if (anim !== a) return;
      if (!a.t0) a.t0 = ts;
      var t = Math.min(1, (ts - a.t0) / a.ms);
      a.apply(a.from + (a.to - a.from) * ease(t));
      if (t < 1) a.raf = requestAnimationFrame(step);
      else { anim = null; if (a.done) a.done(); }
    }
    a.raf = requestAnimationFrame(step);
  }

  function finishAnimation() {
    var a = anim;
    if (!a) return;
    anim = null;
    cancelAnimationFrame(a.raf);
    a.apply(a.to);
    if (a.done) a.done();
  }

  var pull = 0;
  function setPull(x) {
    pull = x;
    document.documentElement.style.transform = x ? 'translate3d(' + (-x) + 'px,0,0)' : '';
  }

  var transitioning = false;
  /** Slides the whole page out (dir 1 = to the left, next chapter) then asks for the neighbour chapter. */
  function slideToChapter(dir, from) {
    transitioning = true;
    animate(from || 0, dir * W, PULL_MS, setPull, function () {
      send(dir > 0 ? 'nextChapter' : 'prevChapter');
    });
  }

  // ---------------------------------------------------------------- layout & navigation

  function layout() {
    if (S.paged) {
      pages = Math.max(1, Math.ceil((se.scrollWidth - 1) / W));
      page = Math.min(page, pages - 1);
      se.scrollLeft = page * W;
    } else {
      pages = 1; page = 0;
      se.scrollLeft = 0;
    }
  }

  function pageOfRect(rect) {
    return Math.max(0, Math.min(pages - 1, Math.floor((rect.left + se.scrollLeft + 1) / W)));
  }

  function setScrollX(x) { se.scrollLeft = x; }

  function goToPage(p, animated) {
    page = Math.max(0, Math.min(pages - 1, p));
    if (S.paged) {
      var x = page * W;
      if (animated) animate(se.scrollLeft, x, PAGE_MS, setScrollX);
      else { finishAnimation(); se.scrollLeft = x; }
    }
    report();
  }

  function goToOffset(off) {
    var I = index();
    if (!I.total) { goToPage(0); return; }
    off = Math.max(0, Math.min(off, I.total - 1));
    while (off < I.total - 1 && /\s/.test(I.text.charAt(off))) off++;
    var rect = rectAt(off);
    if (!rect) { goToPage(0); return; }
    if (S.paged) goToPage(pageOfRect(rect));
    else { se.scrollTop = Math.max(0, rect.top + se.scrollTop - S.marginV); report(); }
  }

  function goToElement(el) {
    if (!el) { goToPage(0); return; }
    var rect = el.getBoundingClientRect();
    if (S.paged) goToPage(pageOfRect(rect));
    else { se.scrollTop = Math.max(0, rect.top + se.scrollTop - S.marginV); report(); }
  }

  function findAnchor(id) {
    var el = document.getElementById(id);
    if (!el) { var named = document.getElementsByName(id); el = named.length ? named[0] : null; }
    return el;
  }

  function goToAnchor(id) { goToElement(findAnchor(id)); }

  function atChapterEnd() { return S.paged ? page >= pages - 1 : se.scrollTop + H >= se.scrollHeight - 2; }
  function atChapterStart() { return S.paged ? page <= 0 : se.scrollTop <= 1; }

  function next() {
    if (transitioning) return;
    anchor = -1;
    if (atChapterEnd()) { if (init.hasNext) slideToChapter(1); else send('bookEnd'); return; }
    if (S.paged) goToPage(page + 1, true);
    else se.scrollBy({ top: H - 48, behavior: S.animations ? 'smooth' : 'auto' });
  }

  function prev() {
    if (transitioning) return;
    anchor = -1;
    if (atChapterStart()) { if (init.hasPrev) slideToChapter(-1); return; }
    if (S.paged) goToPage(page - 1, true);
    else se.scrollBy({ top: -(H - 48), behavior: S.animations ? 'smooth' : 'auto' });
  }

  var reportTimer = null;
  function report() {
    if (!ready) return;
    clearTimeout(reportTimer);
    reportTimer = setTimeout(doReport, S.paged ? 20 : 150);
  }

  function doReport() {
    var sh = Math.max(1, se.scrollHeight);
    var start = startOffset(), end = endOffset(), I = index();
    lastStart = start;
    send('position', {
      page: page, pages: pages, start: start, end: end,
      fraction: S.paged ? page / pages : se.scrollTop / sh,
      progress: S.paged ? (page + 1) / pages : Math.min(1, (se.scrollTop + H) / sh),
      atEnd: atChapterEnd(),
      snippet: I.text.substr(start, 160).replace(/\s+/g, ' ').trim()
    });
  }

  function applyTarget(t) {
    t = t || {};
    anchor = -1;
    if (t.type === 'end') {
      if (S.paged) goToPage(pages - 1);
      else { se.scrollTop = se.scrollHeight; report(); }
    } else if (t.type === 'offset' && t.offset >= 0) {
      goToOffset(t.offset);
    } else if (t.type === 'fraction') {
      if (S.paged) goToPage(Math.round(t.fraction * pages));
      else { se.scrollTop = t.fraction * se.scrollHeight; report(); }
    } else if (t.type === 'anchor' && t.anchor) {
      goToAnchor(t.anchor);
    } else if (t.type === 'search' && t.query) {
      goToSearch(t.query, t.occurrence || 0);
    } else {
      goToPage(0);
    }
  }

  function reportAnchors() {
    var ids = init.anchors || [], out = {};
    for (var i = 0; i < ids.length; i++) {
      var el = findAnchor(ids[i]);
      if (el && el.parentNode) out[ids[i]] = offsetOf(el, 0);
    }
    send('anchors', out);
  }

  // ---------------------------------------------------------------- marks (highlights, search)

  function wrap(start, end, cls, id) {
    var I = index(), segs = [];
    for (var i = 0; i < I.nodes.length; i++) {
      var s = I.starts[i], e = s + I.nodes[i].data.length;
      if (e <= start) continue;
      if (s >= end) break;
      var a = Math.max(start, s) - s, b = Math.min(end, e) - s;
      if (!/\S/.test(I.nodes[i].data.substring(a, b))) continue;
      segs.push([I.nodes[i], a, b]);
    }
    for (var k = segs.length - 1; k >= 0; k--) {
      var node = segs[k][0], a2 = segs[k][1], b2 = segs[k][2];
      if (b2 < node.data.length) node.splitText(b2);
      var target = a2 > 0 ? node.splitText(a2) : node;
      var m = document.createElement('mark');
      m.className = cls;
      if (id) m.setAttribute('data-id', id);
      target.parentNode.insertBefore(m, target);
      m.appendChild(target);
    }
    invalidate();
  }

  function unwrapAll(selector) {
    var ms = document.querySelectorAll(selector);
    if (!ms.length) return;
    var parents = [];
    for (var i = 0; i < ms.length; i++) {
      var m = ms[i], p = m.parentNode;
      while (m.firstChild) p.insertBefore(m.firstChild, m);
      p.removeChild(m);
      parents.push(p);
    }
    for (var j = 0; j < parents.length; j++) parents[j].normalize();
    invalidate();
  }

  function nearest(text, needle, around) {
    var best = -1, from = 0, pos;
    while ((pos = text.indexOf(needle, from)) >= 0) {
      if (best < 0 || Math.abs(pos - around) < Math.abs(best - around)) best = pos;
      from = pos + 1;
    }
    return best;
  }

  function renderHighlights() {
    unwrapAll('mark.lp-hl');
    for (var i = 0; i < highlights.length; i++) {
      var h = highlights[i], s = h.start, e = h.end, text = index().text;
      if (text.substring(s, e) !== h.text) {
        s = nearest(text, h.text, h.start);
        if (s < 0) continue;
        e = s + h.text.length;
      }
      wrap(s, e, 'lp-hl lp-c' + (h.color || 0) + (h.underline ? ' lp-ul' : '') + (h.note ? ' lp-note' : ''), h.id);
    }
  }

  function clearSearchMarks() { unwrapAll('mark.lp-search'); }

  function goToSearch(query, occurrence) {
    clearSearchMarks();
    var text = index().text.toLowerCase(), q = query.toLowerCase(), pos = -1, from = 0;
    for (var i = 0; i <= occurrence; i++) {
      pos = text.indexOf(q, from);
      if (pos < 0) break;
      from = pos + q.length;
    }
    if (pos < 0) { goToPage(0); return; }
    wrap(pos, pos + q.length, 'lp-search');
    goToOffset(pos);
  }

  function unionRect(rects) {
    var l = Infinity, t = Infinity, r = -Infinity, b = -Infinity;
    for (var i = 0; i < rects.length; i++) {
      var x = rects[i];
      if (!x.width && !x.height) continue;
      if (x.right < 0 || x.left > W) continue; // other pages
      l = Math.min(l, x.left); t = Math.min(t, x.top); r = Math.max(r, x.right); b = Math.max(b, x.bottom);
    }
    if (l === Infinity) return null;
    return { left: l / W, top: t / H, right: r / W, bottom: b / H };
  }

  // ---------------------------------------------------------------- selection

  var selActive = false, lastSelAt = 0, selTimer = null;

  document.addEventListener('selectionchange', function () {
    var sel = window.getSelection();
    var has = sel && sel.rangeCount && !sel.isCollapsed;
    if (has || selActive) lastSelAt = Date.now();
    selActive = !!has;
    clearTimeout(selTimer);
    selTimer = setTimeout(function () {
      var sel2 = window.getSelection();
      if (!sel2 || !sel2.rangeCount || sel2.isCollapsed) { send('selectionCleared'); return; }
      var r = sel2.getRangeAt(0);
      var s = offsetOf(r.startContainer, r.startOffset), e = offsetOf(r.endContainer, r.endOffset);
      var text = index().text.substring(s, e);
      if (e <= s || !text.trim()) return;
      send('selection', { start: s, end: e, text: text, rect: unionRect(r.getClientRects()) });
    }, 250);
  });

  function clearSelection() {
    var sel = window.getSelection();
    if (sel) sel.removeAllRanges();
    selActive = false;
  }

  // ---------------------------------------------------------------- touch: drag pages / pull chapters

  var drag = null, suppressClick = false;

  function canPullNext() { return !!init.hasNext; }
  function canPullPrev() { return !!init.hasPrev; }

  document.addEventListener('touchstart', function (e) {
    if (e.touches.length !== 1 || transitioning) { drag = null; return; }
    if (anim) finishAnimation();
    var t = e.touches[0];
    drag = {
      x0: t.clientX, y0: t.clientY, kind: null,
      startPage: page, startX: S.paged ? page * W : 0,
      atStart: atChapterStart(), atEnd: atChapterEnd()
    };
  }, { passive: true });

  document.addEventListener('touchmove', function (e) {
    if (!drag || e.touches.length !== 1) return;
    if (selActive) { drag = null; return; }
    var t = e.touches[0], dx = t.clientX - drag.x0, dy = t.clientY - drag.y0;
    if (!drag.kind) {
      if (Math.abs(dx) < SLOP && Math.abs(dy) < SLOP) return;
      var horizontal = S.paged ? Math.abs(dx) > Math.abs(dy) : Math.abs(dx) > 2 * Math.abs(dy);
      if (!horizontal) { drag.kind = 'none'; return; }
      // In scrolled mode horizontal swipes only change chapter, from the very top/bottom.
      if (!S.paged && !((dx < 0 && drag.atEnd && canPullNext()) || (dx > 0 && drag.atStart && canPullPrev()))) {
        drag.kind = 'none'; return;
      }
      drag.kind = 'h';
      drag.x0 = t.clientX; dx = 0; // start following from here, like a scroll after touch slop
      anchor = -1;
    }
    if (drag.kind !== 'h') return;
    e.preventDefault();
    var max = (pages - 1) * W;
    var desired = drag.startX - dx;
    var scroll = S.paged ? Math.max(0, Math.min(max, desired)) : 0;
    var over = S.paged ? desired - scroll : -dx;
    // Only pull the chapter when the drag started on its first/last page.
    if (over > 0 && !(drag.startPage === pages - 1 && canPullNext())) over = 0;
    if (over < 0 && !(drag.startPage === 0 && canPullPrev())) over = 0;
    if (S.paged) se.scrollLeft = scroll;
    setPull(over);
  }, { passive: false });

  function endDrag() {
    var d = drag;
    drag = null;
    if (!d || d.kind !== 'h') return;
    suppressClick = true;
    setTimeout(function () { suppressClick = false; }, 350);
    if (pull) {
      if (Math.abs(pull) > SNAP) slideToChapter(pull > 0 ? 1 : -1, pull);
      else animate(pull, 0, PULL_MS, setPull);
      return;
    }
    if (!S.paged) return;
    var base = d.startPage * W, x = se.scrollLeft, target = d.startPage;
    if (x > base + SNAP) target++;
    else if (x < base - SNAP) target--;
    goToPage(target, true);
  }

  document.addEventListener('touchend', endDrag, { passive: true });
  document.addEventListener('touchcancel', endDrag, { passive: true });

  // ---------------------------------------------------------------- taps

  function noteRef(a, href) {
    var type = (a.getAttributeNS('http://www.idpf.org/2007/ops', 'type') || a.getAttribute('epub:type') || '');
    if (/noteref/.test(type)) return true;
    var hash = href.indexOf('#') >= 0 ? href.substring(href.indexOf('#') + 1) : '';
    if (!hash) return false;
    var target = findAnchor(hash);
    if (!target) return false;
    for (var el = target; el && el !== document.body; el = el.parentElement) {
      var tt = (el.getAttributeNS && el.getAttributeNS('http://www.idpf.org/2007/ops', 'type')) || el.getAttribute('epub:type') || '';
      if (/(foot|end|rear)?note/.test(tt) || el.nodeName.toLowerCase() === 'aside') return true;
    }
    return false;
  }

  document.addEventListener('click', function (e) {
    if (suppressClick) { suppressClick = false; e.preventDefault(); return; }
    var t = e.target && e.target.nodeType === 1 ? e.target : (e.target && e.target.parentElement);
    if (!t) return;
    if (selActive || Date.now() - lastSelAt < 500) {
      if (selActive) { clearSelection(); send('selectionCleared'); }
      return;
    }
    var a = t.closest('a');
    var href = a && (a.getAttribute('href') || a.getAttributeNS('http://www.w3.org/1999/xlink', 'href'));
    if (href) {
      e.preventDefault();
      var abs = new URL(href, document.baseURI).href;
      send('link', { href: abs, note: noteRef(a, abs), rect: unionRect(a.getClientRects()) });
      return;
    }
    var mark = t.closest('mark.lp-hl');
    if (mark) {
      var id = mark.getAttribute('data-id'), parts = document.querySelectorAll('mark.lp-hl[data-id="' + id + '"]'), rects = [];
      for (var i = 0; i < parts.length; i++) { var cr = parts[i].getClientRects(); for (var j = 0; j < cr.length; j++) rects.push(cr[j]); }
      send('highlightClick', { id: id, rect: unionRect(rects) });
      return;
    }
    clearSearchMarks();
    var img = t.closest('img, image');
    if (img) {
      var src = img.getAttribute('src') || img.getAttribute('href') || img.getAttributeNS('http://www.w3.org/1999/xlink', 'href');
      if (src) { send('image', { src: new URL(src, document.baseURI).href }); return; }
    }
    send('tap', { x: e.clientX / W, y: e.clientY / H });
  }, true);

  window.addEventListener('scroll', function () { if (!S.paged) report(); }, { passive: true });

  var resizeTimer = null;
  window.addEventListener('resize', function () {
    if (!ready) return;
    var off = relayoutAnchor();
    clearTimeout(resizeTimer);
    resizeTimer = setTimeout(function () {
      applyStyle(); layout();
      if (off >= 0) goToOffset(off); else goToPage(0);
    }, 120);
  });

  // ---------------------------------------------------------------- startup

  function go() {
    if (ready) return;
    se = document.scrollingElement || document.documentElement;
    applyStyle();
    layout();
    ready = true;
    applyTarget(init.target);
    document.documentElement.classList.add('lp-ready');
    reportAnchors();
    send('ready');
  }

  function start() {
    if (started) return;
    started = true;
    se = document.scrollingElement || document.documentElement;
    applyStyle();
    renderHighlights();
    var fallback = setTimeout(go, 2500);
    var onLoad = function () {
      clearTimeout(fallback);
      if (document.fonts && document.fonts.ready) document.fonts.ready.then(go, go); else go();
    };
    if (document.readyState === 'complete') onLoad(); else window.addEventListener('load', onLoad);
  }

  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', start); else start();

  // ---------------------------------------------------------------- API used by the app

  window.LP = {
    next: next,
    prev: prev,
    goToPage: function (p) { anchor = -1; goToPage(p, false); },
    applySettings: function (s) {
      var off = relayoutAnchor();
      S = s;
      applyStyle();
      requestAnimationFrame(function () {
        layout();
        if (off >= 0) goToOffset(off); else goToPage(0);
      });
    },
    setHighlights: function (list) {
      highlights = list || [];
      renderHighlights();
      report();
    },
    goToSearch: function (q, n) { anchor = -1; goToSearch(q, n); },
    goToAnchor: function (id) { anchor = -1; goToAnchor(id); },
    goToOffset: function (off) { anchor = -1; goToOffset(off); },
    clearSelection: clearSelection
  };
})();
