#!/usr/bin/env python3
"""
web/patch_main.py - Dynamic patcher for web/main.js.

Locates the Appearance settings block and injects the Desktop Mode toggle,
and optimizes markdown styles and scroll behavior. Safe, idempotent, and
resilient to upstream changes.
"""

import sys
import os
import re

def patch_main(file_path):
    if not os.path.isfile(file_path):
        print(f"[web-patch] file not found: {file_path}", file=sys.stderr)
        return False

    with open(file_path, "r", encoding="utf-8") as f:
        content = f.read()

    modified = False

    # Fix voice left_home unmount abort bug
    lh_idx = content.find('("left_home")')
    if lh_idx != -1:
        lh_win = content[max(0, lh_idx - 120):min(len(content), lh_idx + 1600)]
        lh_m = re.search(
            r'([A-Za-z0-9_$]+)\.current!==([A-Za-z0-9_$]+)\|\|([A-Za-z0-9_$]+)\|\|([A-Za-z0-9_$]+)\("left_home"\)',
            lh_win,
        )
        if lh_m:
            ref_var, gen_var, ws_var, reset_fn = lh_m.groups()
            start_m = re.search(
                rf'if\(!\(([A-Za-z0-9_$]+)\|\|{re.escape(ws_var)}\|\|',
                lh_win[lh_m.end():],
            )
            if start_m:
                starting_var = start_m.group(1)
                content = content.replace(
                    lh_m.group(0),
                    f'{ref_var}.current!=={gen_var}||{ws_var}||{starting_var}||{reset_fn}("left_home")',
                    1,
                )
                print("[web-patch] Patched voice left_home unmount race condition")
                modified = True

    # Separate AbortError from NotReadableError in microphone error handler
    err_anchor = 'case "NotReadableError":case "AbortError":'
    err_idx = content.find(err_anchor)
    if err_idx != -1:
        err_win = content[err_idx:min(len(content), err_idx + 200)]
        err_m = re.search(
            r'case "NotReadableError":case "AbortError":return ([A-Za-z0-9_$]+)\("Microphone is in use or unavailable\."\);',
            err_win,
        )
        if err_m:
            err_fn = err_m.group(1)
            content = content.replace(
                err_m.group(0),
                f'case "NotReadableError":return {err_fn}("Microphone is in use or unavailable.");'
                f'case "AbortError":return {err_fn}("Microphone connection was aborted. Please retry.");',
                1,
            )
            print("[web-patch] Patched voice AbortError message")
            modified = True

    # Use Blob URL fallback for AudioWorklet addModule
    wk_anchor = '.audioWorklet.addModule("data:application/javascript;base64,"+btoa('
    wk_idx = content.find(wk_anchor)
    if wk_idx != -1:
        wk_win = content[max(0, wk_idx - 120):min(len(content), wk_idx + 120)]
        worklet_m = re.search(
            r'([A-Za-z0-9_$]+)\(await ([A-Za-z0-9_$]+)\(([A-Za-z0-9_$]+)\.audioWorklet\.addModule\("data:application/javascript;base64,"\+btoa\(([A-Za-z0-9_$]+)\)\)\)\)',
            wk_win,
        )
        if worklet_m:
            cb, await_fn, ctx_var, src_var = worklet_m.groups()
            content = content.replace(
                worklet_m.group(0),
                f'{cb}(await {await_fn}({ctx_var}.audioWorklet.addModule('
                f'window.URL&&window.Blob?URL.createObjectURL(new Blob([{src_var}],{{type:"application/javascript"}})):'
                f'"data:application/javascript;base64,"+btoa({src_var}))))',
                1,
            )
            print("[web-patch] Patched audioWorklet addModule to use Blob URL fallback")
            modified = True

    # Ensure any pre-existing setDesktopMode(v) call passes the native bridge token.
    legacy_desktop_call = "if(window.Android&&typeof window.Android.setDesktopMode==='function')window.Android.setDesktopMode(v)"
    tokenized_desktop_call = "if(window.Android&&typeof window.Android.setDesktopMode==='function')window.Android.setDesktopMode(window.__AG_NATIVE_BRIDGE_TOKEN__||'',v)"
    if legacy_desktop_call in content:
        content = content.replace(legacy_desktop_call, tokenized_desktop_call)
        print("[web-patch] Upgraded legacy setDesktopMode(v) call to include bridge token")
        modified = True

    # Force plugin OAuth sign-in mode to PLUGIN_AUTH_SIGN_IN_MODE_REDIRECT (1) instead of
    # PLUGIN_AUTH_SIGN_IN_MODE_PASTE (2). Upstream returns 2 for Web/Cider hosts, which uses
    # https://antigravity.google/oauth-callback and fails with Google OAuth redirect_uri_mismatch.
    # On AGY Android, language_server runs locally on 127.0.0.1 so localhost redirect (1) works.
    oauth_mode_pattern = re.compile(
        r'function\s+([A-Za-z0-9_$]+)\(([A-Za-z0-9_$]+)\)\{'
        r'\2=\2\?\.host;'
        r'return\s+\2!==void 0&&\(([A-Za-z0-9_$]+)\(([A-Za-z0-9_$]+)\.Web,\2\)\|\|\3\(\4\.Extension\.Cider,\2\)\)\?2:1\}'
    )
    content, oauth_count = oauth_mode_pattern.subn(r'function \1(\2){return 1}', content)
    if oauth_count > 0:
        print(f"[web-patch] Patched plugin OAuth sign-in mode to REDIRECT (1) ({oauth_count} match)")
        modified = True

    if "Desktop Mode" in content or "ag_desktop_mode" in content:
        print("[web-patch] Desktop Mode toggle already present in main.js")
    else:
        content, ok = inject_desktop_mode(content)
        if not ok:
            return False
        modified = True

    content, changed_pr = hoist_pr_markdown_styles(content)
    if changed_pr:
        modified = True

    content, changed_iib = optimize_scroll_distance(content)
    if changed_iib:
        modified = True

    content, changed_pag = optimize_pagination_and_scroll_anchor(content)
    if changed_pag:
        modified = True

    content, changed_feat = expose_android_features(content)
    if changed_feat:
        modified = True

    content, changed_mss = inject_mobile_settings_search(content)
    if changed_mss:
        modified = True

    content, changed_i18n = fix_i18n_catalog_path(content)
    if changed_i18n:
        modified = True

    content, changed_ac = patch_admin_controls_recovery(content)
    if changed_ac:
        modified = True

    if modified:
        with open(file_path, "w", encoding="utf-8") as f:
            f.write(content)

    return True


def inject_desktop_mode(content):

    # 1. JSX Theme element injection: find Theme element in Appearance
    theme_idx = content.find('{label:"Theme"')
    theme_match = None
    appearance_match = None
    react_id = "A"
    if theme_idx != -1:
        # Search backwards within a reasonable window for createElement
        window_start = max(0, theme_idx - 100)
        window_end = min(len(content), theme_idx + 500)
        window_text = content[window_start:window_end]
        theme_pattern = re.compile(
            r'([A-Za-z0-9_$]+)\.createElement\(([A-Za-z0-9_$]+),\{label:"Theme",.*?onSelect:[A-Za-z0-9_$]+\}\)',
            re.DOTALL,
        )
        theme_match = theme_pattern.search(window_text)
        if theme_match:
            react_id = theme_match.group(1)

    if not theme_match:
        # v2.41.1+: Appearance screen delegates settings to <BU screen="Appearance"/>
        app_idx = content.find('screen:"Appearance"')
        while app_idx != -1:
            app_win_start = max(0, app_idx - 400)
            app_win_end = min(len(content), app_idx + 200)
            app_win = content[app_win_start:app_win_end]
            app_pattern = re.compile(
                r'([A-Za-z0-9_$]+)\.createElement\(([A-Za-z0-9_$]+),\{title:[A-Za-z0-9_$]+,description:[A-Za-z0-9_$]+\},'
                r'\1\.createElement\([A-Za-z0-9_$]+,\{screen:"Appearance"\}\)'
            )
            appearance_match = app_pattern.search(app_win)
            if appearance_match:
                react_id = appearance_match.group(1)
                theme_idx = app_win_start + appearance_match.end()
                break
            app_idx = content.find('screen:"Appearance"', app_idx + 1)

    if not theme_match and not appearance_match:
        print("[web-patch] pattern not matched: theme element not found", file=sys.stderr)
        return content, False

    # 2. State hook injection pattern in Appearance component:
    # Pattern A (legacy): Matches var C=g!==3,D=g!==2,E=F=>G=>{F===t&&v(G)};
    # Search within reasonable distance from theme_idx to avoid slow regex scanning
    search_window = content[max(0, theme_idx - 1200):theme_idx]
    hook_pattern = re.compile(r'(var\s+[A-Za-z0-9_$]+=[A-Za-z0-9_$]+!==3,\s*[A-Za-z0-9_$]+=[A-Za-z0-9_$]+!==2,\s*[A-Za-z0-9_$]+=[A-Za-z0-9_$]+=>\s*[A-Za-z0-9_$]+=>\{.*?\};)')
    hook_match = hook_pattern.search(search_window)

    ret_target = None
    if not hook_match:
        # Pattern B (v2.33.0+): Hook right before the component return statement
        ret_needle = f"return {react_id}.createElement("
        if ret_needle in search_window:
            ret_target = ret_needle

    if not hook_match and not ret_target:
        print(f"[web-patch] patterns not matched: hook=False, ret_target=False", file=sys.stderr)
        return content, False

    hook_code = (
        f"var [isDesktop,setIsDesktop]=(0,{react_id}.useState)(()=>{{"
        "try{if(window.Android&&typeof window.Android.isDesktopMode==='function')return window.Android.isDesktopMode();"
        "var s=localStorage.getItem('ag_desktop_mode');return s===null?!1:s==='true'}catch(_){return !1}});"
        f"var onDesktopToggle=(0,{react_id}.useCallback)(v=>{{"
        "setIsDesktop(v);try{localStorage.setItem('ag_desktop_mode',String(v));"
        "if(window.Android&&typeof window.Android.setDesktopMode==='function')window.Android.setDesktopMode(window.__AG_NATIVE_BRIDGE_TOKEN__||'',v)}catch(_){}},[]);"
        f"var [textZoom,setTextZoom]=(0,{react_id}.useState)(()=>{{"
        "try{if(window.Android&&typeof window.Android.getTextZoom==='function')return window.Android.getTextZoom();"
        "var s=localStorage.getItem('ag_text_zoom');return s===null?100:Number(s)||100}catch(_){return 100}});"
        f"var onTextZoomChange=(0,{react_id}.useCallback)(e=>{{"
        "var v=Number(e&&e.target?e.target.value:e)||100;setTextZoom(v);try{localStorage.setItem('ag_text_zoom',String(v));"
        "if(window.Android&&typeof window.Android.setTextZoom==='function')window.Android.setTextZoom(window.__AG_NATIVE_BRIDGE_TOKEN__||'',v)}catch(_){}},[]);"
    )

    # Detect switch and setting item components
    item_comp = "v3"
    switch_comp = "dX"
    sw_m = re.search(r'createElement\(([A-Za-z0-9_$]+),\{[^\}]*label:[^,]+,[^\}]*rightElement:([A-Za-z0-9_$]+)\.createElement\(([A-Za-z0-9_$]+),\{checked:', content)
    if sw_m:
        item_comp = sw_m.group(1)
        switch_comp = sw_m.group(3)
    else:
        # Fallback to secondary pattern
        re_idx = content.find('rightElement:')
        if re_idx != -1:
            re_window = content[max(0, re_idx - 150):min(len(content), re_idx + 150)]
            item_m = re.search(r'([A-Za-z0-9_$]+)\.createElement\(([A-Za-z0-9_$]+),\{label:[^,]+,description:[^,]+,rightElement:', re_window)
            if item_m:
                item_comp = item_m.group(2)
            sw_m2 = re.search(r'rightElement:[A-Za-z0-9_$]+\.createElement\(([A-Za-z0-9_$]+),\{checked:', re_window)
            if sw_m2:
                switch_comp = sw_m2.group(1)

    desktop_el = (
        f'{react_id}.createElement({item_comp},{{label:"Desktop Mode",description:"Use desktop viewport and user agent for the workspace",'
        f'rightElement:{react_id}.createElement({switch_comp},{{checked:isDesktop,onCheckedChange:onDesktopToggle}})}})'
    )
    scale_el = (
        f'{react_id}.createElement({item_comp},{{label:"Interface Scale",description:"Adjust text and UI zoom level ("+textZoom+"%)",'
        f'rightElement:{react_id}.createElement("div",{{style:{{display:"flex",alignItems:"center",gap:"8px"}}}},'
        f'{react_id}.createElement("input",{{type:"range",min:50,max:200,step:5,value:textZoom,onChange:onTextZoomChange,style:{{width:"110px",accentColor:"var(--vscode-focusBorder, #3b82f6)"}}}}),'
        f'{react_id}.createElement("span",{{style:{{minWidth:"38px",textAlign:"right",fontSize:"12px",opacity:0.8}}}},textZoom+"%"))}})'
    )

    if theme_match:
        orig_theme = theme_match.group(0)
        injected_theme = orig_theme + f',{desktop_el},{scale_el}'
    else:
        orig_theme = appearance_match.group(0)
        card_m = re.search(
            r'var ([A-Za-z0-9_$]+)=\(\{children:[A-Za-z0-9_$]+\}\)=>[A-Za-z0-9_$]+\.createElement\("div",\{className:"agy-card ',
            content,
        )
        if card_m:
            card_comp = card_m.group(1)
            injected_theme = orig_theme + f',{react_id}.createElement({card_comp},null,{desktop_el},{scale_el})'
        else:
            injected_theme = orig_theme + f',{desktop_el},{scale_el}'

    if hook_match:
        orig_hook = hook_match.group(1)
        content = content.replace(orig_hook, hook_code + orig_hook, 1)
    else:
        pre_theme = content[:theme_idx]
        post_theme = content[theme_idx:]
        last_ret_pos = pre_theme.rfind(ret_target)
        if last_ret_pos == -1:
            print("[web-patch] failed to locate return statement before theme element", file=sys.stderr)
            return content, False
        pre_theme = pre_theme[:last_ret_pos] + hook_code + ret_target + pre_theme[last_ret_pos + len(ret_target):]
        content = pre_theme + post_theme

    content = content.replace(orig_theme, injected_theme, 1)

    print("[web-patch] Successfully patched Desktop Mode toggle into main.js (mobile by default, English)")
    return content, True


def _split_top_level_args(expr):
    args = []
    buf = []
    depth = 0
    in_str = False
    quote_ch = ""
    escaped = False
    for ch in expr:
        if in_str:
            buf.append(ch)
            if escaped:
                escaped = False
            elif ch == "\\":
                escaped = True
            elif ch == quote_ch:
                in_str = False
            continue
        if ch in ('"', "'"):
            in_str = True
            quote_ch = ch
            buf.append(ch)
        elif ch in "([{":
            depth += 1
            buf.append(ch)
        elif ch in ")]}":
            if depth > 0:
                depth -= 1
            buf.append(ch)
        elif ch == "," and depth == 0:
            args.append("".join(buf).strip())
            buf = []
        else:
            buf.append(ch)
    tail = "".join(buf).strip()
    if tail:
        args.append(tail)
    return args


def _find_call_end(text, open_paren_idx):
    depth = 0
    in_str = False
    quote_ch = ""
    escaped = False
    for i in range(open_paren_idx, len(text)):
        ch = text[i]
        if in_str:
            if escaped:
                escaped = False
            elif ch == "\\":
                escaped = True
            elif ch == quote_ch:
                in_str = False
            continue
        if ch in ('"', "'"):
            in_str = True
            quote_ch = ch
        elif ch == "(":
            depth += 1
        elif ch == ")":
            depth -= 1
            if depth == 0:
                return i
    return -1


def hoist_pr_markdown_styles(content):
    if "_agPrCss" in content or 'data-agy="pr-markdown-styles"' in content:
        print("[web-patch] pR markdown styles already hoisted")
        return content, False

    cm_idx = content.find('.displayName="CustomMarkdown"')
    if cm_idx == -1:
        print("[web-patch] warning: CustomMarkdown anchor not found; skipping pR style hoist", file=sys.stderr)
        return content, False

    win_start = max(0, cm_idx - 14000)
    win = content[win_start:cm_idx]

    md_rel = win.find('["data-markdown-root"]:""')
    if md_rel == -1:
        print("[web-patch] warning: data-markdown-root anchor not found in CustomMarkdown", file=sys.stderr)
        return content, False

    comp_matches = list(re.finditer(r'var ([A-Za-z0-9_$]+)=([A-Za-z0-9_$]+)\.memo\(', win[:md_rel]))
    if not comp_matches:
        print("[web-patch] warning: CustomMarkdown component declaration not found", file=sys.stderr)
        return content, False
    decl_m = comp_matches[-1]
    decl_start = decl_m.start()

    style_m = re.search(r'([A-Za-z0-9_$]+)\.createElement\("style",null,', win[md_rel:])
    if not style_m:
        print("[web-patch] warning: CustomMarkdown style element not found", file=sys.stderr)
        return content, False
    create_start = md_rel + style_m.start()
    open_paren = md_rel + style_m.start() + len(style_m.group(1)) + len(".createElement")
    close_paren = _find_call_end(win, open_paren)
    if close_paren == -1:
        print("[web-patch] warning: CustomMarkdown style call closing paren not found", file=sys.stderr)
        return content, False

    args_str = win[md_rel + style_m.end():close_paren]
    args = _split_top_level_args(args_str)
    static_args = []
    cond_var = None
    divider_expr = None
    for idx, arg in enumerate(args):
        if arg.startswith('"') and arg.endswith('"') and len(arg) >= 2:
            static_args.append(arg)
        elif idx == len(args) - 1:
            cond_m = re.fullmatch(r'([A-Za-z0-9_$]+)&&("(?:[^"\\]|\\.)*")', arg)
            if not cond_m:
                print("[web-patch] warning: unexpected CustomMarkdown trailing style arg", file=sys.stderr)
                return content, False
            cond_var, divider_expr = cond_m.groups()
        else:
            print("[web-patch] warning: unexpected CustomMarkdown static style arg", file=sys.stderr)
            return content, False

    if not static_args:
        return content, False

    static_expr = "+".join(static_args)
    divider_block = ""
    call_arg = "!1"
    if cond_var and divider_expr:
        call_arg = f"!!{cond_var}"
        divider_block = (
            'if(j&&!_agPrD){_agPrD=!0;'
            'if(!h.querySelector(\'style[data-agy="pr-markdown-divider-styles"]\')){'
            'var d=document.createElement("style");'
            'd.setAttribute("data-agy","pr-markdown-divider-styles");'
            f'd.textContent={divider_expr};'
            'h.appendChild(d)}}'
        )

    helper = (
        'var _agPrS=!1,_agPrD=!1;'
        'function _agPrCss(j){'
        'if(typeof document==="undefined")return;'
        'var h=document.head||document.documentElement;'
        'if(!h)return;'
        'if(!_agPrS){_agPrS=!0;'
        'if(!h.querySelector(\'style[data-agy="pr-markdown-styles"]\')){'
        'var s=document.createElement("style");'
        's.setAttribute("data-agy","pr-markdown-styles");'
        f's.textContent={static_expr};'
        'h.appendChild(s)}}'
        f'{divider_block}}}'
    )

    new_win = (
        win[:decl_start]
        + helper
        + win[decl_start:create_start]
        + f"(_agPrCss({call_arg}),null)"
        + win[close_paren + 1:]
    )
    content = content[:win_start] + new_win + content[cm_idx:]
    print("[web-patch] Hoisted CustomMarkdown (pR) static CSS into document.head")
    return content, True


def optimize_scroll_distance(content):
    if "_agLatestTurn" in content:
        print("[web-patch] IIb scroll distance optimization already present")
        return content, False

    anchor = "'[data-turn-content=\"latest\"]'"
    idx = content.find(anchor)
    if idx == -1:
        print("[web-patch] warning: IIb anchor not found; skipping scroll distance optimization", file=sys.stderr)
        return content, False

    win_start = max(0, idx - 180)
    win_end = min(len(content), idx + 260)
    win = content[win_start:win_end]

    iib_m = re.search(
        r'function ([A-Za-z0-9_$]+)\(([A-Za-z0-9_$]+)\)\{'
        r'var ([A-Za-z0-9_$]+)=typeof \2\.querySelector==="function"\?\2\.querySelector\(\'\[data-turn-content="latest"\]\'\):null;'
        r'return \3\?\(\3=\3\.getBoundingClientRect\(\)\.bottom,\2=\2\.getBoundingClientRect\(\)\.bottom,\3-\2\):'
        r'\2\.scrollHeight-\2\.clientHeight-\2\.scrollTop\}',
        win,
    )
    if not iib_m:
        print("[web-patch] warning: IIb function pattern not matched", file=sys.stderr)
        return content, False

    fn_name, a_var, b_var = iib_m.groups()
    replacement = (
        'var _agLatestTurn=typeof WeakMap==="function"?new WeakMap:null;'
        f'function {fn_name}({a_var}){{'
        f'var _raw={a_var}.scrollHeight-{a_var}.clientHeight-{a_var}.scrollTop;'
        f'if(_raw>Math.max(2000,{a_var}.clientHeight*2))return _raw;'
        f'var {b_var}=_agLatestTurn?_agLatestTurn.get({a_var}):null;'
        f'if(!{b_var}||(typeof {b_var}.isConnected==="boolean"&&!{b_var}.isConnected)||'
        f'(typeof {b_var}.getAttribute==="function"&&{b_var}.getAttribute("data-turn-content")!=="latest")||'
        f'(typeof {a_var}.contains==="function"&&!{a_var}.contains({b_var}))){{'
        f'{b_var}=typeof {a_var}.querySelector==="function"?{a_var}.querySelector(\'[data-turn-content="latest"]\'):null;'
        f'if(_agLatestTurn){{if({b_var})_agLatestTurn.set({a_var},{b_var});else _agLatestTurn.delete({a_var})}}}}'
        f'return {b_var}?({b_var}={b_var}.getBoundingClientRect().bottom,{a_var}={a_var}.getBoundingClientRect().bottom,{b_var}-{a_var}):_raw}}'
    )
    new_win = win[:iib_m.start()] + replacement + win[iib_m.end():]
    content = content[:win_start] + new_win + content[win_end:]
    print(f"[web-patch] Optimized {fn_name}() latest-turn lookup & distant scroll fast-path")
    return content, True


def optimize_pagination_and_scroll_anchor(content):
    changed = False

    # 1. Reduce upward pagination batch size (Imb) so upward scrolling doesn't mount 50 turns at once.
    imb_new = "expansion:{minBatchSize:8,multiplier:.35,maxBatchSize:15},timing:{throttleMs:150,"
    imb_old = "expansion:{minBatchSize:15,multiplier:.5,maxBatchSize:50},timing:{throttleMs:100,"
    if imb_new in content:
        print("[web-patch] Pagination batch sizes already tuned")
    elif imb_old in content:
        content = content.replace(imb_old, imb_new, 1)
        print("[web-patch] Tuned upward pagination batch size (8..15 steps, 150ms throttle)")
        changed = True
    else:
        print("[web-patch] warning: Imb pagination config not found", file=sys.stderr)

    # 2. Coordinate cEb ($P) scrollTop restoration with cQ overflowAnchor & rAF-coalesced button updates.
    if "_agRestoreAnchor" in content:
        print("[web-patch] Scroll anchor coordination & cQ rAF coalescing already present")
        return content, changed

    anc_idx = content.find("getSnapshotBeforeUpdate(")
    while anc_idx != -1 and "anchorKey" not in content[anc_idx:anc_idx + 120]:
        anc_idx = content.find("getSnapshotBeforeUpdate(", anc_idx + 1)
    if anc_idx == -1:
        print("[web-patch] warning: cEb getSnapshotBeforeUpdate anchor not found", file=sys.stderr)
        return content, changed

    win_start = max(0, anc_idx - 1200)
    win_end = min(len(content), anc_idx + 5200)
    win = content[win_start:win_end]

    beb_m = re.search(
        r'(const|var) ([A-Za-z0-9_$]+)=new WeakMap;\s*'
        r'function ([A-Za-z0-9_$]+)\(([A-Za-z0-9_$]+),([A-Za-z0-9_$]+)\)\{\s*'
        r'return performance\.now\(\)-\5\.markedAt<=250&&Math\.abs\(\4\.scrollTop-\5\.targetTop\)<=2\}\s*'
        r'function ([A-Za-z0-9_$]+)\(([A-Za-z0-9_$]+)\)\{\s*'
        r'var ([A-Za-z0-9_$]+)=\2\.get\(\7\);\s*'
        r'if\(!\8\)return!1;\s*'
        r'if\(\3\(\7,\8\)\)return queueMicrotask\(\(\)=>\{\2\.get\(\7\)===\8&&\2\.delete\(\7\)\}\),!0;\s*'
        r'\2\.delete\(\7\);return!1\}',
        win,
    )
    if not beb_m:
        print("[web-patch] warning: $P/aEb/bEb block not matched", file=sys.stderr)
        return content, changed

    decl_kw, p_map, aeb_fn, a1_v, b1_v, beb_fn, a2_v, b2_v = beb_m.groups()
    beb_replacement = (
        f'{decl_kw} {p_map}=new WeakMap,_agRestoreAnchor=new WeakMap;'
        f'function {aeb_fn}({a1_v},{b1_v}){{return performance.now()-{b1_v}.markedAt<=250&&Math.abs({a1_v}.scrollTop-{b1_v}.targetTop)<=2}}'
        f'function {beb_fn}({a2_v}){{var {b2_v}={p_map}.get({a2_v});if(!{b2_v})return!1;'
        f'if({aeb_fn}({a2_v},{b2_v}))return queueMicrotask(()=>{{if({p_map}.get({a2_v})==={b2_v}){{{p_map}.delete({a2_v});_agRestoreAnchor.get({a2_v})?.()}}}}),!0;'
        f'{p_map}.delete({a2_v});_agRestoreAnchor.get({a2_v})?.();return!1}}'
    )
    win = win[:beb_m.start()] + beb_replacement + win[beb_m.end():]

    # Patch cEb lifecycle methods so native overflow-anchor pauses during $P restoration.
    unmount_m = re.search(
        rf'componentWillUnmount\(\)\{{\s*var ([A-Za-z0-9_$]+)=this\.props\.viewportRef\.current;\s*\1&&{re.escape(p_map)}\.delete\(\1\);\s*([A-Za-z0-9_$]+)\(this\)\}}',
        win,
    )
    snap_m = re.search(
        r'getSnapshotBeforeUpdate\(([A-Za-z0-9_$]+)\)\{\s*var ([A-Za-z0-9_$]+)=this\.props,[A-Za-z0-9_$]+=\2\.anchorKey,[^;]+,([A-Za-z0-9_$]+)=\2\.viewportRef\.current;\s*'
        r'if\(\1\.anchorKey===[A-Za-z0-9_$]+\)return null;\s*'
        r'if\(\2\.disabled\|\|!\3\|\|[A-Za-z0-9_$]+\?\.\(\)\)return [A-Za-z0-9_$]+\(this\),null;',
        win,
    )
    cdu_m = re.search(
        rf'componentDidUpdate\(\s*([A-Za-z0-9_$]+)\s*,\s*([A-Za-z0-9_$]+)\s*,\s*([A-Za-z0-9_$]+)\s*\)\{{\s*'
        rf'if\(\(\1=this\.props\.viewportRef\.current\)&&\3&&\3\.length!==0\)\{{'
        rf'.*?{re.escape(p_map)}\.set\(\1,\{{targetTop:([A-Za-z0-9_$]+),markedAt:performance\.now\(\)\}}\).*?\}}\s*'
        rf'render\(\)\{{return this\.props\.children\}}\}}',
        win,
        re.DOTALL,
    )
    if not unmount_m or not snap_m or not cdu_m:
        print("[web-patch] warning: cEb lifecycle patterns not matched", file=sys.stderr)
        return content, changed

    # Patch cQ z() and scroll listener inside win.
    cq_z_m = re.search(
        r'var ([A-Za-z0-9_$]+)=\(0,([A-Za-z0-9_$]+)\.useCallback\)\(\(\)=>\{\s*'
        r'var ([A-Za-z0-9_$]+)=([A-Za-z0-9_$]+)\.current;\s*'
        r'\3&&\(\3\.style\.overflowAnchor=\s*([A-Za-z0-9_$]+)\.current&&!([A-Za-z0-9_$]+)\.current\?"none":"auto"\)\},\[\]\)',
        win,
    )
    if not cq_z_m:
        print("[web-patch] warning: cQ overflowAnchor callback not matched", file=sys.stderr)
        return content, changed

    z_fn, react_cb, d_z, m_ref, p_ref, y_ref = cq_z_m.groups()
    cq_scroll_m = re.search(
        rf'\{{var ([A-Za-z0-9_$]+)={re.escape(m_ref)}\.current;\s*if\(\1\)\{{\s*var ([A-Za-z0-9_$]+)=\(\)=>\{{\s*'
        rf'var [A-Za-z0-9_$]+={re.escape(m_ref)}\.current;if\([A-Za-z0-9_$]+\)\{{.*?'
        rf'{re.escape(z_fn)}\(\),[A-Za-z0-9_$]+\.current\?\.\({re.escape(p_ref)}\.current\)\);\s*'
        rf'([A-Za-z0-9_$]+)\(([A-Za-z0-9_$]+)\);\s*'
        rf'([A-Za-z0-9_$]+)\.current=\4;\s*([A-Za-z0-9_$]+)\.current=([A-Za-z0-9_$]+)\}}\}};\s*'
        rf'\1\.addEventListener\("scroll",\2,\{{passive:!0\}}\);\s*'
        rf'return\(\)=>\{{(\1\.removeEventListener\("scroll",\2\))\}}',
        win[cq_z_m.end():],
        re.DOTALL,
    )
    if not cq_scroll_m:
        print("[web-patch] warning: cQ scroll listener not matched", file=sys.stderr)
        return content, changed

    # Apply replacements onto win carefully using unique substrings we just verified.
    unmount_new = (
        f'componentWillUnmount(){{clearTimeout(this._agAnchorTimer);this._agAnchorTimer=0;'
        f'var {unmount_m.group(1)}=this.props.viewportRef.current;'
        f'{unmount_m.group(1)}&&({p_map}.delete({unmount_m.group(1)}),_agRestoreAnchor.get({unmount_m.group(1)})?.());'
        f'{unmount_m.group(2)}(this)}}'
    )
    win = win.replace(unmount_m.group(0), unmount_new, 1)

    snap_new = snap_m.group(0) + f'{snap_m.group(3)}.style.overflowAnchor="none";'
    win = win.replace(snap_m.group(0), snap_new, 1)

    cdu_old = cdu_m.group(0)
    cdu_a, cdu_b, cdu_c, cdu_h = cdu_m.groups()
    cdu_head_m = re.match(
        rf'componentDidUpdate\(\s*{re.escape(cdu_a)}\s*,\s*{re.escape(cdu_b)}\s*,\s*{re.escape(cdu_c)}\s*\)\{{\s*'
        rf'if\(\({re.escape(cdu_a)}=this\.props\.viewportRef\.current\)&&{re.escape(cdu_c)}&&{re.escape(cdu_c)}\.length!==0\)\{{',
        cdu_old,
    )
    cdu_set_old = f'{p_map}.set({cdu_a},{{targetTop:{cdu_h},markedAt:performance.now()}})'
    cdu_set_new = f'(_agOk=!0,{p_map}.set({cdu_a},{{targetTop:{cdu_h},markedAt:performance.now()}}))'
    cdu_end_m = re.search(r'\}\s*render\(\)\{return this\.props\.children\}\}$', cdu_old)
    if not cdu_head_m or cdu_set_old not in cdu_old or not cdu_end_m:
        print("[web-patch] warning: cEb componentDidUpdate splice mismatch", file=sys.stderr)
        return content, changed
    cdu_head_new = f'componentDidUpdate({cdu_a},{cdu_b},{cdu_c}){{var _agOk=!1;if(({cdu_a}=this.props.viewportRef.current)&&{cdu_c}&&{cdu_c}.length!==0){{'
    cdu_end_new = (
        f'clearTimeout(this._agAnchorTimer);this._agAnchorTimer=0;'
        f'if({cdu_a}){{if(_agOk){{var _agVp={cdu_a};'
        f'this._agAnchorTimer=setTimeout(()=>{{this._agAnchorTimer=0;var _p={p_map}.get(_agVp);'
        f'_p&&!{aeb_fn}(_agVp,_p)&&{p_map}.delete(_agVp);_agRestoreAnchor.get(_agVp)?.()}},260)}}'
        f'else if({cdu_c}!==null){{_agRestoreAnchor.get({cdu_a})?.()}}}}}}'
        f'render(){{return this.props.children}}}}'
    )
    cdu_new = cdu_head_new + cdu_old[cdu_head_m.end():cdu_end_m.start()].replace(cdu_set_old, cdu_set_new, 1) + cdu_end_new
    win = win.replace(cdu_old, cdu_new, 1)

    cq_z_new = (
        f'var {z_fn}=(0,{react_cb}.useCallback)(()=>{{'
        f'var {d_z}={m_ref}.current;if({d_z}){{'
        f'var _agOa={p_ref}.current&&!{y_ref}.current?"none":"auto",_agP;'
        f'if(_agOa==="auto"&&(_agP={p_map}.get({d_z}))&&{aeb_fn}({d_z},_agP))return;'
        f'{d_z}.style.overflowAnchor=_agOa}}}},[])'
    )
    win = win.replace(cq_z_m.group(0), cq_z_new, 1)

    vp_d, e_fn, c_fn, j_var, q_ref, r_ref, i_var, cleanup_stmt = cq_scroll_m.groups()
    scroll_old = cq_scroll_m.group(0)
    scroll_hdr_m = re.match(
        rf'\{{var {re.escape(vp_d)}={re.escape(m_ref)}\.current;\s*if\({re.escape(vp_d)}\)\{{\s*var {re.escape(e_fn)}=\(\)=>\{{',
        scroll_old,
    )
    scroll_tail_m = re.search(
        rf'{re.escape(c_fn)}\({re.escape(j_var)}\);\s*{re.escape(q_ref)}\.current={re.escape(j_var)};\s*{re.escape(r_ref)}\.current={re.escape(i_var)}\}}\}};\s*'
        rf'{re.escape(vp_d)}\.addEventListener\("scroll",{re.escape(e_fn)},\{{passive:!0\}}\);\s*'
        rf'return\(\)=>\{{{re.escape(cleanup_stmt)}\}}$',
        scroll_old,
    )
    if not scroll_hdr_m or not scroll_tail_m:
        print("[web-patch] warning: cQ scroll header/tail mismatch", file=sys.stderr)
        return content, changed
    scroll_hdr_new = f'{{var {vp_d}={m_ref}.current;if({vp_d}){{_agRestoreAnchor.set({vp_d},{z_fn});var _agRaf=0,_agFlush=()=>{{_agRaf=0;{c_fn}()}};var {e_fn}=()=>{{'
    scroll_tail_new = (
        f'if({p_ref}.current){{if(_agRaf&&typeof cancelAnimationFrame==="function"){{cancelAnimationFrame(_agRaf);_agRaf=0}}{c_fn}({j_var})}}'
        f'else if(typeof requestAnimationFrame==="function"){{_agRaf||(_agRaf=requestAnimationFrame(_agFlush))}}'
        f'else{{{c_fn}({j_var})}};{q_ref}.current={j_var};{r_ref}.current={i_var}}}}};'
        f'{vp_d}.addEventListener("scroll",{e_fn},{{passive:!0}});'
        f'return()=>{{_agRestoreAnchor.get({vp_d})==={z_fn}&&_agRestoreAnchor.delete({vp_d});'
        f'_agRaf&&typeof cancelAnimationFrame==="function"&&cancelAnimationFrame(_agRaf);'
        f'{cleanup_stmt}}}'
    )
    scroll_new = scroll_hdr_new + scroll_old[scroll_hdr_m.end():scroll_tail_m.start()] + scroll_tail_new
    win = win.replace(scroll_old, scroll_new, 1)

    content = content[:win_start] + win + content[win_end:]
    print("[web-patch] Coordinated cEb/cQ overflowAnchor restoration & rAF-coalesced scroll button updates")
    return content, True


def expose_android_features(content):
    """Enable standalone-compatible features gated away from Web / Web.Mobile."""
    changed = False

    # 1. Gemini API Keys (Settings > Models & Usage > API Keys): allow Web/Web.Mobile alongside Electron.
    content, n_gated = re.subn(
        r'(geminiApiKeys:\{feature:\{enabled:!1\},\s*applyAll:\[\{runtimeGating:\{host:\[([A-Za-z0-9_$]+)\.Electron)\]\}(,feature:\{enabled:!0\}\}\])',
        r'\1,\2.Web,\2.Web.Mobile]}\3',
        content,
    )
    content, n_plain = re.subn(
        r'geminiApiKeys:\{feature:\{enabled:!1\}\}',
        'geminiApiKeys:{feature:{enabled:!0}}',
        content,
    )
    if n_gated or n_plain:
        print(f"[web-patch] Exposed geminiApiKeys feature for Web/Mobile (gated={n_gated}, plain={n_plain})")
        changed = True

    # 2. Wire Android relaunchApp bridge fallback in API Keys Relaunch button.
    if "window.Android.relaunchApp" not in content:
        content, n = re.subn(
            r'(function [A-Za-z0-9_$]+\(\{isActive:[A-Za-z0-9_$]+,flushDraftRef:[A-Za-z0-9_$]+\}\)\{[^;]{0,200}?=)([A-Za-z0-9_$]+)\(\)\.get\("electronNativeFeature"\)\?\.relaunchApp',
            r'\1\2().get("electronNativeFeature")?.relaunchApp??(typeof window!=="undefined"&&window.Android&&typeof window.Android.relaunchApp==="function"?()=>window.Android.relaunchApp(window.__AG_NATIVE_BRIDGE_TOKEN__||""):void 0)',
            content,
            count=1,
        )
        if n:
            print("[web-patch] Bridged Android relaunchApp for Gemini API Key Relaunch button")
            changed = True

    # 3. Seasonal touches (holidayFrost): allow Web.Mobile alongside Web.Desktop/Electron.
    content, n = re.subn(
        r'(holidayFrost:\{feature:\{enabled:!1,ignoreDate:!1\},\s*applyAll:\[\{runtimeGating:\{host:\[([A-Za-z0-9_$]+)\.Web\.Desktop),(\2\.Electron\],customFlag:"enable-holiday-frost"\},feature:\{enabled:!0\}\},\{runtimeGating:\{host:\[\2\.Web\.Desktop),(\2\.Electron\],customFlag:"enable-holiday-frost-ignore-date"\})',
        r'\1,\2.Web.Mobile,\3,\2.Web.Mobile,\4',
        content,
        count=1,
    )
    if n:
        print("[web-patch] Exposed holidayFrost (Seasonal touches) for Web.Mobile")
        changed = True

    # 4. Settings Search: enable by default and remove the Web.Mobile + narrow killer override.
    content, n = re.subn(
        r'settingsSearch:\{feature:\{enabled:!(?:1|0)\},\s*applyAll:\[\{runtimeGating:\{customFlag:"enable-settings-search"\},feature:\{enabled:!0\}\}\],\s*important:\[\{runtimeGating:\{host:\[([A-Za-z0-9_$]+)\.Extension\]\},feature:null\},\s*\{runtimeGating:\{host:\[\1\.Web\.Mobile\],viewportWidthCohort:\["narrow"\]\},feature:null\}\s*\]\}',
        r'settingsSearch:{feature:{enabled:!0},applyAll:[{runtimeGating:{customFlag:"enable-settings-search"},feature:{enabled:!0}}],important:[{runtimeGating:{host:[\1.Extension]},feature:null}]}',
        content,
        count=1,
    )
    if n:
        print("[web-patch] Enabled settingsSearch for mobile and web")
        changed = True

    # 5. Worker diffComputation & fileTokenization: allow Web.Mobile alongside Web.Desktop/Electron.
    content, n = re.subn(
        r'(diffComputation:\{feature:[A-Za-z0-9_$]+,\s*applyFirst:\[\{runtimeGating:\{host:\[([A-Za-z0-9_$]+)\.Web\.Desktop),(\2\.Electron\]\},\s*get feature\(\))',
        r'\1,\2.Web.Mobile,\3',
        content,
        count=1,
    )
    if n:
        print("[web-patch] Exposed diffComputation worker for Web.Mobile")
        changed = True

    content, n = re.subn(
        r'(fileTokenization:\{feature:null,\s*applyAll:\[\{runtimeGating:\{customFlag:"enable-enhanced-file-viewer",\s*host:\[([A-Za-z0-9_$]+)\.Web\.Desktop),(\2\.Electron\]\},\s*get feature\(\))',
        r'\1,\2.Web.Mobile,\3',
        content,
        count=1,
    )
    if n:
        print("[web-patch] Exposed fileTokenization for Web.Mobile")
        changed = True

    return content, changed


def inject_mobile_settings_search(content):
    """Render the settings search combobox at the top of the mobile Settings root view."""
    if "_agSs" in content:
        print("[web-patch] Mobile settings search already present")
        return content, False

    ss_idx = content.find('"data-settings-search"')
    if ss_idx == -1:
        print("[web-patch] warning: settings search input anchor not found; skipping mobile settings search", file=sys.stderr)
        return content, False
    pec_win = content[max(0, ss_idx - 2500):ss_idx]
    pec_matches = re.findall(
        r'function ([A-Za-z0-9_$]+)\(\{screens:[A-Za-z0-9_$]+,query:[A-Za-z0-9_$]+,onQueryChange:[A-Za-z0-9_$]+\}\)\{',
        pec_win,
    )
    if not pec_matches:
        print("[web-patch] warning: settings search component not found; skipping mobile settings search", file=sys.stderr)
        return content, False
    pec_fn = pec_matches[-1]

    # Add optional mobile prop so mobile Settings uses bg-background, px-4 alignment, and touch sizing.
    content, n_pec_sig = re.subn(
        rf'(function {re.escape(pec_fn)}\(\{{screens:[A-Za-z0-9_$]+,query:[A-Za-z0-9_$]+,onQueryChange:[A-Za-z0-9_$]+)(\}}\)\{{)',
        r'\1,mobile:_agMob\2',
        content,
        count=1,
    )
    if n_pec_sig:
        content = content.replace(
            'className:"sticky top-0 bg-sidebar px-2 pt-3 pb-1"',
            'className:_agMob?"sticky top-0 z-10 bg-background px-4 pt-2 pb-2":"sticky top-0 bg-sidebar px-2 pt-3 pb-1"',
            1,
        )
        content = content.replace(
            'className:"agy-field focus-within-ring relative flex items-center h-8 rounded-lg bg-sidebar-muted border border-border"',
            'className:_agMob?"agy-field focus-within-ring relative flex items-center h-9 rounded-lg bg-muted border border-border":"agy-field focus-within-ring relative flex items-center h-8 rounded-lg bg-sidebar-muted border border-border"',
            1,
        )
        _row_cls = '"mx-2 px-2 py-1 rounded-lg cursor-pointer flex flex-col scroll-mt-14",'
        _row_idx = content.find(_row_cls)
        if _row_idx != -1:
            _row_win = content[max(0, _row_idx - 32):_row_idx + len(_row_cls)]
            _row_new, _rn = re.subn(
                r'([A-Za-z0-9_$]+)\("mx-2 px-2 py-1 rounded-lg cursor-pointer flex flex-col scroll-mt-14",',
                r'\1(_agMob?"mx-4 px-3 py-2 rounded-lg cursor-pointer flex flex-col scroll-mt-14":"mx-2 px-2 py-1 rounded-lg cursor-pointer flex flex-col scroll-mt-14",',
                _row_win,
                count=1,
            )
            if _rn:
                content = content[:max(0, _row_idx - 32)] + _row_new + content[_row_idx + len(_row_cls):]

    uac_idx = content.find('text:"Settings"')
    if uac_idx == -1:
        uac_idx = content.find('isScreenVisible("Provide Feedback")')
    if uac_idx == -1:
        print("[web-patch] warning: mobile Settings root anchor not found", file=sys.stderr)
        return content, False
    win_start = max(0, uac_idx - 1200)
    win_end = min(len(content), uac_idx + 2500)
    win = content[win_start:win_end]

    m1 = re.search(
        r'([A-Za-z0-9_$]+)\(\)\.settings\.isScreenVisible\("Provide Feedback"\),'
        r'\{sharedNavItems:([A-Za-z0-9_$]+),globalScreens:[A-Za-z0-9_$]+,workspaces:[A-Za-z0-9_$]+,showWorkspacesSection:[A-Za-z0-9_$]+\}=[A-Za-z0-9_$]+\(\);'
        r'([A-Za-z0-9_$]+)=\[\.\.\.\2\.filter\([^\n;]+\];',
        win,
    )
    m2 = re.search(
        r'return ([A-Za-z0-9_$]+)\.createElement\("div",\{ref:([A-Za-z0-9_$]+)\.setHost,className:"relative h-full w-full overflow-hidden"\},'
        r'\1\.createElement\(([A-Za-z0-9_$]+),\{offset:-[A-Za-z0-9_$]+,active:[A-Za-z0-9_$]+,depth:0,footer:(.*?)\},'
        r'(\1\.createElement\([A-Za-z0-9_$]+,\{text:(?:"Settings"|[A-Za-z0-9_$]+)\}\))',
        win,
        re.DOTALL,
    )
    if not m1 or not m2:
        print("[web-patch] warning: mobile Settings component pattern not matched", file=sys.stderr)
        return content, False

    xk_fn, shared_var, screens_var = m1.groups()
    react_id, _, fgb_comp, footer_expr, settings_hdr = m2.groups()

    fgb_call_start = m2.start() + m2.group(0).find(f'{react_id}.createElement({fgb_comp},')
    open_paren = fgb_call_start + len(f'{react_id}.createElement')
    close_paren = _find_call_end(win, open_paren)
    if close_paren == -1:
        print("[web-patch] warning: mobile Settings depth-0 panel closing paren not found", file=sys.stderr)
        return content, False

    hdr_rel = m2.start(5)
    body_children = win[hdr_rel:close_paren]

    hooks = (
        f'var _agSs={xk_fn}().get("settingsSearch")?.enabled??!1,'
        f'[_agSq,_agSetSq]=(0,{react_id}.useState)(""),'
        f'_agSb=_agSq.trim()!=="";'
    )
    rest_children = body_children[len(settings_hdr):].lstrip(",")
    search_ui = (
        f'{settings_hdr},'
        f'_agSs&&{react_id}.createElement({pec_fn},'
        f'{{screens:[...({shared_var}.includes("Account")?["Account"]:[]),...{screens_var}],'
        f'query:_agSq,onQueryChange:_agSetSq,mobile:!0}}),'
        f'!_agSb&&{react_id}.createElement({react_id}.Fragment,null,{rest_children})'
    )

    footer_start = m2.start(4)
    new_win = (
        win[:m2.start()]
        + hooks
        + win[m2.start():footer_start]
        + f'_agSb?void 0:({footer_expr})'
        + win[m2.end(4):hdr_rel]
        + search_ui
        + win[close_paren:]
    )
    content = content[:win_start] + new_win + content[win_end:]
    print("[web-patch] Injected Settings Search (PEc) into mobile Settings root view")
    return content, True

def fix_i18n_catalog_path(content):
    """Strip /generated from main.js basePrefix so /i18n/<locale>.json resolves to web/i18n/."""
    anchor = '/i18n/${encodeURIComponent('
    idx = content.find(anchor)
    if idx == -1:
        return content, False
    win_start = max(0, idx - 800)
    win_end = idx + 100
    win = content[win_start:win_end]
    if '.replace(/\\/generated$/,"")' in win:
        return content, False
    pattern = re.compile(
        r'(if\(!([A-Za-z0-9_$]+)\.pathname\.endsWith\("/main\.js"\)\|\|\2\.pathname\.startsWith\("//"\)\)continue;'
        r'let [A-Za-z0-9_$]+=\2\.pathname\.slice\(0,-8\))(;)'
    )
    new_win, n = pattern.subn(r'\1.replace(/\\/generated$/,"")\3', win, count=1)
    if n == 0:
        print("[web-patch] warning: i18n catalog basePrefix pattern not matched", file=sys.stderr)
        return content, False
    print("[web-patch] Fixed i18n catalog basePrefix for ./generated/main.js -> /i18n/<locale>.json")
    return content[:win_start] + new_win + content[win_end:], True


def patch_admin_controls_recovery(content):
    """Ensure AdminControlsContext retries failed account fetches and refreshes on network/stream recovery."""
    anchor = '[AdminControlsContext] Failed to fetch admin controls'
    idx = content.find(anchor)
    if idx == -1:
        print("[web-patch] warning: AdminControlsContext anchor not found", file=sys.stderr)
        return content, False

    win_start = max(0, idx - 900)
    win_end = min(len(content), idx + 2000)
    win = content[win_start:win_end]

    if '"agy:network-online"' in win and '==="failed"||P;' not in win:
        return content, False

    changed = False

    # 1. Re-fetch admin controls on agy:network-online and agy:stream-recover in addition to window focus.
    focus_pat = re.compile(
        r'window\.addEventListener\("focus",([A-Za-z0-9_$]+)\);return\(\)=>\s*\{window\.removeEventListener\("focus",\1\)\}'
    )
    new_win, n1 = focus_pat.subn(
        r'window.addEventListener("focus",\1);window.addEventListener("agy:network-online",\1);window.addEventListener("agy:stream-recover",\1);return()=>{window.removeEventListener("focus",\1);window.removeEventListener("agy:network-online",\1);window.removeEventListener("agy:stream-recover",\1)}',
        win,
        count=1,
    )
    if n1:
        win = new_win
        changed = True
    elif '"agy:network-online"' not in win:
        print("[web-patch] warning: AdminControlsContext focus listener pattern not matched", file=sys.stderr)

    # 2. Include accountFetchStatus === "failed" in retry condition so transient code=13 errors keep polling.
    acct_pat = re.compile(
        r'([A-Za-z0-9_$]+)=([A-Za-z0-9_$]+)\?\.accountKey===([A-Za-z0-9_$]+)\?"loaded":([A-Za-z0-9_$]+)===\3\?"failed":"loading";'
    )
    acct_m = acct_pat.search(win)
    if acct_m:
        acct_status_var = acct_m.group(1)
        retry_pat2 = re.compile(
            r'(var [A-Za-z0-9_$]+=([A-Za-z0-9_$]+)==="failed"\|\|)([A-Za-z0-9_$]+)(;\(0,[A-Za-z0-9_$]+\.useEffect\)\(\(\)=>\{if\([A-Za-z0-9_$]+\)\{var [A-Za-z0-9_$]+=setInterval\(\(\)=>\s*\{[A-Za-z0-9_$]+\(\)\},3E4\))'
        )
        new_win, n2 = retry_pat2.subn(
            rf'\1{acct_status_var}==="failed"||\3\4',
            win,
            count=1,
        )
        if n2:
            win = new_win
            changed = True
        elif f'{acct_status_var}==="failed"' not in win:
            print("[web-patch] warning: AdminControlsContext retry condition not matched", file=sys.stderr)
    else:
        print("[web-patch] warning: AdminControlsContext accountFetchStatus variable not found", file=sys.stderr)

    if changed:
        print("[web-patch] Patched AdminControlsContext retry & network-online recovery")
        return content[:win_start] + win + content[win_end:], True
    return content, False


if __name__ == "__main__":
    path = sys.argv[1] if len(sys.argv) > 1 else os.path.join(os.path.dirname(__file__), "main.js")
    if not patch_main(path):
        sys.exit(1)
