#!/usr/bin/env python3
"""
web/patch_main.py - Dynamic patcher for web/main.js (applied to staged copy).

Patches:
1. Appearance settings: injects Desktop Mode toggle and UI Scale selector.
2. Folder picker (New Project / Open Folder): defaults initialPath to
   /storage/emulated/0/Documents (with /storage/emulated/0 fallback) and
   adds a touch-friendly quick-jump bar (Documents, Downloads, Storage,
   System Picker).

Safe, idempotent, and resilient to obfuscated identifier changes.
"""

import os
import re
import sys


def _patch_appearance(content: str) -> tuple[str, bool]:
    if "Desktop Mode" in content and "UI Scale" in content and "App Lock" in content and "Remote Agents" in content:
        print("[web-patch] Desktop Mode, UI Scale, App Lock, and Remote Agents already present in main.js")
        return content, True

    theme_idx = content.find('{label:"Theme"')
    theme_match = None
    react_id = "A"
    theme_comp = "YKb"
    if theme_idx != -1:
        window_start = max(0, theme_idx - 100)
        window_end = min(len(content), theme_idx + 500)
        window_text = content[window_start:window_end]
        theme_pattern = re.compile(
            r'([A-Za-z0-9_$]+)\.createElement\(([A-Za-z0-9_$]+),\{label:"Theme",.*?onSelect:[A-Za-z0-9_$]+\}\)'
        )
        theme_match = theme_pattern.search(window_text)
        if theme_match:
            react_id = theme_match.group(1)
            theme_comp = theme_match.group(2)

    hook_match = None
    hook_offset = 0
    if theme_idx != -1:
        hook_window_start = max(0, theme_idx - 400)
        hook_window = content[hook_window_start:theme_idx]
        hook_pattern = re.compile(
            rf'return\s+{re.escape(react_id)}\.createElement\({re.escape(react_id)}\.Fragment,null,\s*'
            rf'{re.escape(react_id)}\.createElement\([A-Za-z0-9_$]+,\{{title:"Appearance",id:"theme"'
        )
        hook_match = hook_pattern.search(hook_window)
        hook_offset = hook_window_start

    if not hook_match or not theme_match:
        print(
            f"[web-patch] appearance patterns not matched: hook={bool(hook_match)}, theme={bool(theme_match)}",
            file=sys.stderr,
        )
        return content, False

    orig_hook = hook_match.group(0)
    hook_abs_start = hook_offset + hook_match.start()
    hook_abs_end = hook_offset + hook_match.end()
    injected_hook = (
        f"var [isDesktop,setIsDesktop]=(0,{react_id}.useState)(()=>{{"
        "try{if(window.Android&&typeof window.Android.isDesktopMode==='function')return window.Android.isDesktopMode();"
        "var s=localStorage.getItem('ag_desktop_mode');return s===null?!1:s==='true'}catch(_){return !1}});"
        f"var onDesktopToggle=(0,{react_id}.useCallback)(v=>{{"
        "setIsDesktop(v);try{localStorage.setItem('ag_desktop_mode',String(v));"
        "if(window.Android&&typeof window.Android.setDesktopMode==='function')window.Android.setDesktopMode(v);"
        "if(typeof window.__agApplyUiScale==='function')window.__agApplyUiScale()}catch(_){}},[]);"
        f"var [uiScale,setUiScale]=(0,{react_id}.useState)(()=>{{"
        "try{if(typeof window.__agGetUiScale==='function')return window.__agGetUiScale();"
        "var u=parseInt(localStorage.getItem('ag_ui_scale')||'115',10);return u>=100&&u<=150?u:115}catch(_){return 115}});"
        f"var onUiScaleSelect=(0,{react_id}.useCallback)(v=>{{"
        "setUiScale(v);try{localStorage.setItem('ag_ui_scale',String(v));"
        "if(typeof window.__agApplyUiScale==='function')window.__agApplyUiScale(v)}catch(_){}},[]);"
        "var canAppLock=(()=>{try{return !!(window.Android&&typeof window.Android.canUseBiometricLock==='function'&&window.Android.canUseBiometricLock())}catch(_){return !1}})();"
        f"var [appLock,setAppLock]=(0,{react_id}.useState)(()=>{{"
        "try{return !!(window.Android&&typeof window.Android.isBiometricLockEnabled==='function'&&window.Android.isBiometricLockEnabled())}catch(_){return !1}});"
        f"var onAppLockToggle=(0,{react_id}.useCallback)(v=>{{"
        "try{var t=window.__AG_NATIVE_BRIDGE_TOKEN__||'';"
        "if(window.Android&&typeof window.Android.setBiometricLockEnabled==='function'){var ok=window.Android.setBiometricLockEnabled(t,v);setAppLock(ok?v:!1)}}catch(_){}},[]);"
        + orig_hook
    )

    item_comp = "tU"
    switch_comp = "wU"
    item_m = re.search(
        r'[A-Za-z0-9_$]+\.createElement\(([A-Za-z0-9_$]+),\{label:[^,]+,description:[^,]+,rightElement:',
        content,
    )
    if item_m:
        item_comp = item_m.group(1)
    sw_m = re.search(r'rightElement:[A-Za-z0-9_$]+\.createElement\(([A-Za-z0-9_$]+),\{checked:', content)
    if sw_m:
        switch_comp = sw_m.group(1)

    orig_theme = theme_match.group(0)
    injected_theme = (
        orig_theme
        + f',{react_id}.createElement({item_comp},{{label:"Desktop Mode",description:"Use desktop viewport and user agent for the workspace",'
        + f'rightElement:{react_id}.createElement({switch_comp},{{checked:isDesktop,onCheckedChange:onDesktopToggle}})}})'
        + f',{react_id}.createElement({theme_comp},{{label:"UI Scale",value:uiScale,options:[100,115,125,140],'
        + 'resolveOptionToDescription:v=>v===115?"115% (Mobile)":v+"%",onSelect:onUiScaleSelect})'
        + f',canAppLock&&{react_id}.createElement({item_comp},{{label:"App Lock",description:"Require fingerprint or screen lock when opening Antigravity",'
        + f'rightElement:{react_id}.createElement({switch_comp},{{checked:appLock,onCheckedChange:onAppLockToggle}})}})'
        + f',{react_id}.createElement({item_comp},{{label:"Remote Agents & PC Control",description:"Open official Antigravity cloud & desktop Remote Control",'
        + f'rightElement:{react_id}.createElement("button",{{type:"button",className:"px-3 py-1.5 rounded-lg text-xs font-semibold bg-primary text-primary-foreground",'
        + 'onClick:()=>{try{var t=window.__AG_NATIVE_BRIDGE_TOKEN__||"";if(window.Android&&typeof window.Android.openRemoteConsole==="function")window.Android.openRemoteConsole(t,"");else window.open("https://antigravity.google.com","_blank","noopener")}catch(_){}}},"Open")})'
    )

    content = content[:hook_abs_start] + injected_hook + content[hook_abs_end:]
    content = content.replace(orig_theme, injected_theme, 1)
    print("[web-patch] Successfully patched Desktop Mode, UI Scale, App Lock, and Remote Agents into main.js")
    return content, True


def _patch_folder_picker(content: str) -> tuple[str, bool]:
    if "agy-folder-shortcuts" in content and "/storage/emulated/0/Documents" in content:
        print("[web-patch] Folder picker Documents default & quick-jump bar already present in main.js")
        return content, True

    # 1. Default initialPath in showInteractiveFolderPicker call to /storage/emulated/0/Documents
    init_pattern = re.compile(
        r'(\(\{initialPath:)([A-Za-z0-9_$]+)(,fetchDirectoryContents:)'
    )
    init_match = init_pattern.search(content)
    if not init_match:
        print("[web-patch] folder picker initialPath pattern not matched", file=sys.stderr)
        return content, False

    path_arg = init_match.group(2)
    initial_expr = (
        f'((p)=>p&&p!=="/"&&!p.startsWith("/data/")?p:"/storage/emulated/0/Documents")({path_arg})'
    )
    content = (
        content[:init_match.start()]
        + init_match.group(1)
        + initial_expr
        + init_match.group(3)
        + content[init_match.end():]
    )

    # 2. Fallback in iqb/PNc when /storage/emulated/0/Documents read fails + quick-jump bar in title
    iqb_head_pattern = re.compile(
        r'var\s+([A-Za-z0-9_$]+)=\(\{isOpen:([A-Za-z0-9_$]+),initialPath:([A-Za-z0-9_$]+),'
        r'onSelectFolder:([A-Za-z0-9_$]+),onClose:([A-Za-z0-9_$]+),fetchDirectoryContents:([A-Za-z0-9_$]+),'
        r'statPath:([A-Za-z0-9_$]+),createDirectory:([A-Za-z0-9_$]+)\}\)=>'
        r'\{var\s+\[([A-Za-z0-9_$]+),([A-Za-z0-9_$]+)\]=\(0,([A-Za-z0-9_$]+)\.useState\)\(\3\),'
        r'\[([A-Za-z0-9_$]+),([A-Za-z0-9_$]+)\]=\(0,\11\.useState\)\([A-Za-z0-9_$]+\(\3\)\)'
    )
    iqb_match = iqb_head_pattern.search(content)
    if not iqb_match:
        print("[web-patch] folder picker component (iqb) signature not matched", file=sys.stderr)
        return content, False

    on_select = iqb_match.group(4)
    on_close = iqb_match.group(5)
    path_var = iqb_match.group(9)
    set_path_var = iqb_match.group(10)
    react_id = iqb_match.group(11)
    set_input_var = iqb_match.group(13)

    iqb_start = iqb_match.start()
    iqb_window = content[iqb_start:iqb_start + 5200]

    # Patch fallback on read error when Documents doesn't exist
    catch_pattern = re.compile(
        r'\.catch\(([A-Za-z0-9_$]+)=>\{([A-Za-z0-9_$]+)&&\(([A-Za-z0-9_$]+)\(("directory_read_failed"|[A-Za-z0-9_$]+\.DIRECTORY_READ_FAILED),\1 instanceof Error\?`Failed to fetch directory contents: \$\{\1\.message\}`:\s*\1\),([A-Za-z0-9_$]+)\(\[\]\),([A-Za-z0-9_$]+)\(!1\)\)\}\)'
    )
    catch_match = catch_pattern.search(iqb_window)
    if not catch_match:
        print("[web-patch] folder picker catch block not matched", file=sys.stderr)
        return content, False

    err_v, guard_v, rec_v, err_code, set_items_v, set_load_v = catch_match.groups()
    catch_repl = (
        f'.catch({err_v}=>{{{guard_v}&&({path_var}==="/storage/emulated/0/Documents"?'
        f'({set_path_var}("/storage/emulated/0"),{set_input_var}("/storage/emulated/0/")):'
        f'({rec_v}({err_code},{err_v} instanceof Error?`Failed to fetch directory contents: ${{{err_v}.message}}`:{err_v}),'
        f'{set_items_v}([]),{set_load_v}(!1)))}})'
    )
    iqb_window = iqb_window[:catch_match.start()] + catch_repl + iqb_window[catch_match.end():]

    # Locate E (nav callback) and QuickPick render inside iqb_window
    nav_match = re.search(
        rf'var\s+([A-Za-z0-9_$]+)=\(0,{re.escape(react_id)}\.useCallback\)\(([A-Za-z0-9_$]+)=>\{{{re.escape(set_path_var)}\(\2\);{re.escape(set_input_var)}\([A-Za-z0-9_$]+\(\2\)\)\}},\[\]\)',
        iqb_window,
    )
    if not nav_match:
        print("[web-patch] folder picker nav callback not matched", file=sys.stderr)
        return content, False
    nav_fn = nav_match.group(1)

    qp_pattern = re.compile(
        rf'({re.escape(react_id)}\.createElement\(([A-Za-z0-9_$]+),\{{items:[A-Za-z0-9_$]+,zClassName:"z-\[5100\]",\s*selectOrClose:[A-Za-z0-9_$]+,inputBoxProps:\{{placeholder:"Type absolute path or navigate folders\.\.\.")'
    )
    qp_match = qp_pattern.search(iqb_window)
    if not qp_match:
        print("[web-patch] folder picker QuickPick render not matched", file=sys.stderr)
        return content, False

    shortcut_bar = (
        f'title:{react_id}.createElement("div",{{className:"agy-folder-shortcuts"}},'
        f'{react_id}.createElement("button",{{type:"button",className:"agy-folder-chip"+({path_var}==="/storage/emulated/0/Documents"||{path_var}.startsWith("/storage/emulated/0/Documents/")?" is-active":""),onMouseDown:ev=>ev.preventDefault(),onClick:()=>{nav_fn}("/storage/emulated/0/Documents")}},"Documents"),'
        f'{react_id}.createElement("button",{{type:"button",className:"agy-folder-chip"+({path_var}==="/storage/emulated/0/Download"||{path_var}.startsWith("/storage/emulated/0/Download/")?" is-active":""),onMouseDown:ev=>ev.preventDefault(),onClick:()=>{nav_fn}("/storage/emulated/0/Download")}},"Downloads"),'
        f'{react_id}.createElement("button",{{type:"button",className:"agy-folder-chip"+({path_var}==="/storage/emulated/0"?" is-active":""),onMouseDown:ev=>ev.preventDefault(),onClick:()=>{nav_fn}("/storage/emulated/0")}},"Storage"),'
        f'typeof window.dialog?.showOpenDialog==="function"&&{react_id}.createElement("button",{{type:"button",className:"agy-folder-chip is-system",onMouseDown:ev=>ev.preventDefault(),onClick:()=>{{window.dialog.showOpenDialog().then(p=>{{if(p){{{on_select}(p);{on_close}()}}}})}}}},"System Picker")'
        f'),'
    )

    qp_prefix = qp_match.group(1)
    marker = 'zClassName:"z-[5100]",'
    qp_replaced = qp_prefix.replace(marker, marker + shortcut_bar, 1)
    iqb_window = iqb_window[:qp_match.start()] + qp_replaced + iqb_window[qp_match.end():]
    content = content[:iqb_start] + iqb_window + content[iqb_start + 5200:]

    print("[web-patch] Successfully patched folder picker Documents default and quick-jump bar into main.js")
    return content, True


def patch_main(file_path):
    if not os.path.isfile(file_path):
        print(f"[web-patch] file not found: {file_path}", file=sys.stderr)
        return False

    with open(file_path, "r", encoding="utf-8") as f:
        content = f.read()

    content, ok_appearance = _patch_appearance(content)
    content, ok_folder = _patch_folder_picker(content)
    if not (ok_appearance and ok_folder):
        return False

    with open(file_path, "w", encoding="utf-8") as f:
        f.write(content)
    return True


if __name__ == "__main__":
    path = sys.argv[1] if len(sys.argv) > 1 else os.path.join(os.path.dirname(__file__), "main.js")
    if not patch_main(path):
        sys.exit(1)
