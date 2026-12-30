"""Turns privacy-policy.md into privacy-policy.html, one page with no other files. Needs: pip install markdown"""
from pathlib import Path

import markdown

here = Path(__file__).parent
body = markdown.markdown((here / "privacy-policy.md").read_text("utf-8"), extensions=["tables", "sane_lists"])
body = body.replace("<table>", '<div class="table"><table>').replace("</table>", "</table></div>")
(here / "privacy-policy.html").write_text(f"""<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>Badminton Buddy: Privacy Policy</title>
<meta name="description" content="How the Badminton Buddy app handles your information.">
<style>
:root {{ color-scheme: light dark; --bg: #f8f8f5; --text: #202421; --muted: #4c554f; --accent: #00634b; --line: #c3cdc6; }}
@media (prefers-color-scheme: dark) {{ :root {{ --bg: #111714; --text: #eef4f0; --muted: #c1cdc5; --accent: #75d9b5; --line: #3e4c44; }} }}
body {{ margin: 0; background: var(--bg); color: var(--text); font: 17px/1.6 system-ui, sans-serif; }}
main {{ max-width: 44rem; margin: 0 auto; padding: 2.5rem 1.25rem 4rem; overflow-wrap: break-word; }}
h1 {{ font-size: 2rem; line-height: 1.2; margin: 0 0 .5rem; }}
h2 {{ font-size: 1.3rem; line-height: 1.3; margin: 2.5rem 0 .5rem; color: var(--accent); }}
a {{ color: var(--accent); }}
li {{ margin: .4rem 0; }}
h1 + p {{ color: var(--muted); }}
.table {{ overflow-x: auto; }}
table {{ border-collapse: collapse; width: 100%; font-size: .95rem; }}
th, td {{ text-align: left; vertical-align: top; padding: .6rem .75rem .6rem 0; border-bottom: 1px solid var(--line); }}
</style>
</head>
<body>
<main>
{body}
</main>
</body>
</html>
""", "utf-8")
