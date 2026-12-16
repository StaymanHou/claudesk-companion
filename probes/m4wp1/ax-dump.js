// M4 WP1 (read-only): dump Claudesk's accessibility tree as one line per element, for ax_focus.py.
// It changes nothing on the Mac: no activate, no click, no keystroke. System Events only READS.
//
//   osascript -l JavaScript probes/m4wp1/ax-dump.js [marker]
//
// Line format (fields separated by a TAB):
//   front	<1|0>                          Claudesk is the frontmost app
//   el	<depth>	<role>	<.classes>	<F|->	[extra]
// [extra] is set on two kinds of element only, and never carries text:
//   - the active filmstrip tile: tile=<scratch|other> (its workspace name, AXHelp, starts with "scratch-" or not);
//   - a CodeMirror content element (.cm-content): len=<chars> lines=<n> marker=<1|0>.
// Workspace names and editor text stay on the Mac: only lengths, counts and booleans are printed.
// Heavy subtrees (file tree, terminal viewport, editor lines) are not descended into.
function run(argv) {
  const marker = argv.length > 0 ? String(argv[0]) : '';
  const se = Application('System Events');
  const procs = se.processes.whose({ name: 'Claudesk' });
  if (procs.length === 0) return 'front\t0\nerror\tno-claudesk';
  const p = procs[0];
  const out = ['front\t' + (p.frontmost() ? 1 : 0)];
  const SKIP = ['file-tree-body', 'xterm-viewport', 'xterm-decoration-container', 'cm-content', 'cm-gutters'];
  function attr(el, name) {
    try { return el.attributes.byName(name).value(); } catch (e) { return null; }
  }
  function walk(el, depth) {
    if (depth > 14) return;
    let role = '';
    try { role = el.role(); } catch (e) {}
    const cl = attr(el, 'AXDOMClassList');
    const classes = cl ? cl.join('.') : '';
    let focused = false;
    try { focused = el.focused(); } catch (e) {}
    let extra = '';
    if (classes.indexOf('filmstrip-tile--active') >= 0) {
      // The tile's AXHelp is the workspace name ("scratch-a"); its title is "Switch to <name>".
      const t = String(attr(el, 'AXHelp') || String(attr(el, 'AXTitle') || '').replace(/^Switch to /, ''));
      extra = 'tile=' + (/^scratch-/.test(t) ? 'scratch' : 'other');
    } else if (classes.split('.').indexOf('cm-content') >= 0) {
      const v = String(attr(el, 'AXValue') || '');
      extra = 'len=' + v.length + ' lines=' + (v.length ? v.split('\n').length : 0) +
        ' marker=' + (marker && v.indexOf(marker) >= 0 ? 1 : 0);
    }
    out.push(['el', depth, role, classes ? '.' + classes : '', focused ? 'F' : '-', extra].join('\t'));
    if (SKIP.some(function (s) { return classes.split('.').indexOf(s) >= 0; })) return;
    let kids = [];
    try { kids = el.uiElements(); } catch (e) {}
    for (let i = 0; i < kids.length; i++) walk(kids[i], depth + 1);
  }
  const wins = p.windows();
  if (wins.length === 0) { out.push('error\tno-window'); return out.join('\n'); }
  walk(wins[0], 0);
  return out.join('\n');
}
