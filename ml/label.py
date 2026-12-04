"""The labelling tool of the real set (3.4.2 AC-2.3).

Usage:
    python ml/label.py <private dir>

The private directory holds one subdirectory per person (P1 ... Pn) with the certificates. The tool serves a page on
127.0.0.1 only, on a random port, with a random token in the URL; every request without the token or with another
Host header is refused. The page shows each document with the fields the engine read (from ``<dir>/ml/rows.jsonl``
when ``tools/ml-dataset.ps1 -Private`` ran before) and saves ``<dir>/truth.json`` atomically after each document;
a new start resumes at the first document without an answer. PDF pages are rendered to PNG on the server (pypdfium2),
so a scanned PDF shows the same in every browser.

Keys: Enter accepts the fields as shown (after a correction too), Alt+U marks the document unreadable, Alt+S names
another file as the same certificate, Alt+B goes back one document.
"""

from __future__ import annotations

import argparse
import hmac
import html
import io
import json
import mimetypes
import os
import re
import secrets
import sys
import threading
from http import HTTPStatus
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import parse_qs, urlsplit

import pypdfium2 as pdfium

LOOPBACK = "127.0.0.1"
EXTENSIONS = {".png", ".jpg", ".jpeg", ".webp", ".pdf"}
FIELDS = ("titleUk", "awardingOrganization", "awardDate")
KINDS = ("school", "university", "sport", "science", "civic", "other")
STATUSES = ("labelled", "unreadable")
MAX_BODY = 64 * 1024
RENDER_SCALE = 2.0
RENDER_PIXELS = 2000
PDFIUM = threading.Lock()
PERSON = re.compile(r"P\d+")


class Store:
    """The documents of a private directory and their answers in ``truth.json``."""

    def __init__(self, directory: Path) -> None:
        self.directory = directory.resolve()
        self.truth_file = self.directory / "truth.json"
        self.lock = threading.Lock()
        self.names = sorted(
            path.relative_to(self.directory).as_posix()
            for person in sorted(self.directory.glob("P*")) if person.is_dir() and PERSON.fullmatch(person.name)
            for path in person.rglob("*") if path.is_file() and path.suffix.lower() in EXTENSIONS)
        self.truth = json.loads(self.truth_file.read_text(encoding="utf-8")) if self.truth_file.exists() else {}
        self.read = self._read_fields()

    def _read_fields(self) -> dict[str, dict[str, str]]:
        rows = self.directory / "ml" / "rows.jsonl"
        fields: dict[str, dict[str, str]] = {}
        if rows.exists():
            for line in rows.read_text(encoding="utf-8").splitlines():
                if line.strip():
                    row = json.loads(line)
                    if row.get("found"):
                        fields.setdefault(row["document"], {})[row["field"]] = row.get("value") or ""
        return fields

    def first_open(self) -> int:
        """The index of the first document without an answer, or the number of documents."""
        return next((i for i, name in enumerate(self.names) if name not in self.truth), len(self.names))

    def path(self, name: str) -> Path:
        """The file of a listed document."""
        if name not in self.names:
            raise KeyError(name)
        return self.directory / name

    def entry(self, name: str) -> dict:
        """The saved answer of a document, or the engine's fields as the starting point."""
        if name not in self.names:
            raise KeyError(name)
        saved = self.truth.get(name)
        pages = self.pages(name)
        if saved is not None:
            return {**saved, "saved": True, "pages": pages}
        read = self.read.get(name, {})
        return {"status": "labelled", "kind": "other", "sameAs": None, "saved": False, "pages": pages,
                **{field: read.get(field, "") for field in FIELDS}}

    def pages(self, name: str) -> int:
        """The number of pages to show: one for an image, the page count of a PDF, zero for a PDF that fails."""
        file = self.path(name)
        if file.suffix.lower() != ".pdf":
            return 1
        with PDFIUM:
            try:
                document = pdfium.PdfDocument(file)
            except pdfium.PdfiumError:
                return 0
            try:
                return len(document)
            finally:
                document.close()

    def render(self, name: str, page: int) -> bytes:
        """One page of a PDF as PNG, its longer side at most ``RENDER_PIXELS``; KeyError when there is none."""
        file = self.path(name)
        if file.suffix.lower() != ".pdf":
            raise KeyError(name)
        with PDFIUM:
            try:
                document = pdfium.PdfDocument(file)
            except pdfium.PdfiumError as error:
                raise KeyError(name) from error
            try:
                if not 0 <= page < len(document):
                    raise KeyError(name)
                pdf_page = document[page]
                longer = max(pdf_page.get_size())
                if longer <= 0:
                    raise KeyError(name)
                image = pdf_page.render(scale=min(RENDER_SCALE, RENDER_PIXELS / longer)).to_pil()
            except pdfium.PdfiumError as error:
                raise KeyError(name) from error
            finally:
                document.close()
        buffer = io.BytesIO()
        image.save(buffer, format="PNG")
        return buffer.getvalue()

    def save(self, answer: dict) -> None:
        """Validates an answer and writes ``truth.json`` atomically."""
        name = answer.get("name")
        if name not in self.names:
            raise ValueError("unknown document")
        status = answer.get("status")
        kind = answer.get("kind")
        same_as = answer.get("sameAs") or None
        if status not in STATUSES or kind not in KINDS:
            raise ValueError("unknown status or kind")
        if same_as is not None and (same_as not in self.names or same_as == name):
            raise ValueError("unknown sameAs document")
        entry = {"status": status, "kind": kind, "sameAs": same_as}
        for field in FIELDS:
            value = answer.get(field)
            entry[field] = value.strip() if isinstance(value, str) and status == "labelled" else None
        with self.lock:
            self.truth[name] = entry
            write_atomically(self.truth_file, json.dumps(self.truth, ensure_ascii=False, indent=1, sort_keys=True))


def write_atomically(path: Path, text: str) -> None:
    """Writes a file through a temporary file in the same directory and a rename."""
    temporary = path.with_name(path.name + ".tmp")
    with temporary.open("w", encoding="utf-8") as out:
        out.write(text)
        out.flush()
        os.fsync(out.fileno())
    os.replace(temporary, path)


def make_server(directory: Path, host: str = LOOPBACK, port: int = 0,
                token: str | None = None) -> ThreadingHTTPServer:
    """Builds the server; it refuses any address but 127.0.0.1."""
    if host != LOOPBACK:
        raise ValueError("the labelling tool binds to 127.0.0.1 only")
    store = Store(directory)
    secret = token or secrets.token_urlsafe(24)
    server = ThreadingHTTPServer((LOOPBACK, port), _handler(store, secret))
    server.token = secret
    server.store = store
    return server


def _handler(store: Store, token: str) -> type[BaseHTTPRequestHandler]:
    class Handler(BaseHTTPRequestHandler):
        server_version = "label"
        sys_version = ""

        def log_message(self, format: str, *args) -> None:  # noqa: A002 - names a file otherwise
            return

        def _allowed(self, query: dict[str, list[str]]) -> bool:
            given = query.get("token", [""])[0]
            host = self.headers.get("Host", "")
            expected = f"{LOOPBACK}:{self.server.server_address[1]}"
            return hmac.compare_digest(given, token) and host == expected

        def _send(self, status: int, body: bytes, content_type: str, nonce: str | None = None) -> None:
            self.send_response(status)
            self.send_header("Content-Type", content_type)
            self.send_header("Content-Length", str(len(body)))
            self.send_header("Cache-Control", "no-store")
            self.send_header("Referrer-Policy", "no-referrer")
            self.send_header("X-Content-Type-Options", "nosniff")
            script = f"'nonce-{nonce}'" if nonce else "'none'"
            self.send_header("Content-Security-Policy",
                             f"default-src 'self'; script-src {script}; style-src 'unsafe-inline'; "
                             "object-src 'none'; frame-ancestors 'none'")
            self.end_headers()
            self.wfile.write(body)

        def _json(self, status: int, value: object) -> None:
            self._send(status, json.dumps(value, ensure_ascii=False).encode("utf-8"), "application/json")

        def do_GET(self) -> None:  # noqa: N802 - the name of the standard library hook
            url = urlsplit(self.path)
            query = parse_qs(url.query)
            if not self._allowed(query):
                self._send(HTTPStatus.FORBIDDEN, b"forbidden", "text/plain")
                return
            name = query.get("name", [""])[0]
            try:
                if url.path == "/":
                    nonce = secrets.token_urlsafe(12)
                    self._send(HTTPStatus.OK, page(nonce).encode("utf-8"), "text/html; charset=utf-8", nonce)
                elif url.path == "/api/state":
                    self._json(HTTPStatus.OK, {"names": store.names, "start": store.first_open(),
                                               "done": [n for n in store.names if n in store.truth],
                                               "kinds": list(KINDS)})
                elif url.path == "/api/entry":
                    self._json(HTTPStatus.OK, store.entry(name))
                elif url.path == "/api/file":
                    file = store.path(name)
                    kind = mimetypes.guess_type(file.name)[0] or "application/octet-stream"
                    self._send(HTTPStatus.OK, file.read_bytes(), kind)
                elif url.path == "/api/page":
                    number = query.get("page", [""])[0]
                    if not number.isdigit():
                        raise KeyError(number)
                    self._send(HTTPStatus.OK, store.render(name, int(number)), "image/png")
                else:
                    self._send(HTTPStatus.NOT_FOUND, b"not found", "text/plain")
            except KeyError:
                self._send(HTTPStatus.NOT_FOUND, b"not found", "text/plain")

        def do_POST(self) -> None:  # noqa: N802 - the name of the standard library hook
            url = urlsplit(self.path)
            length_header = self.headers.get("Content-Length", "0")
            length = int(length_header) if length_header.isdigit() else 0
            body = self.rfile.read(length) if 0 < length <= MAX_BODY else b""
            if not self._allowed(parse_qs(url.query)) or url.path != "/api/save":
                self._send(HTTPStatus.FORBIDDEN, b"forbidden", "text/plain")
                return
            if not body or self.headers.get("Content-Type") != "application/json":
                self._send(HTTPStatus.BAD_REQUEST, b"bad request", "text/plain")
                return
            try:
                store.save(json.loads(body))
            except (ValueError, AttributeError):
                self._send(HTTPStatus.BAD_REQUEST, b"bad request", "text/plain")
                return
            self._json(HTTPStatus.OK, {"start": store.first_open()})

    return Handler


def page(nonce: str) -> str:
    """The labelling page."""
    fields = "".join(
        f'<label>{html.escape(field)}<input id="{field}" autocomplete="off"></label>' for field in FIELDS)
    return f"""<!doctype html>
<html lang="en"><head><meta charset="utf-8"><title>Labelling</title>
<style>
body {{ font-family: system-ui, sans-serif; margin: 0; display: grid; grid-template-columns: 1fr 26rem;
       height: 100vh; background: #f6f6f4; color: #1d1d1b; }}
#view {{ overflow: auto; background: #444; }} #view img {{ max-width: 100%; display: block; margin-bottom: .5rem; }}
form {{ padding: 1rem; display: flex; flex-direction: column; gap: .6rem; overflow: auto; }}
label {{ display: flex; flex-direction: column; font-size: .8rem; gap: .2rem; }}
input, select {{ font-size: 1rem; padding: .3rem; }} .keys {{ font-size: .8rem; color: #555; }}
#status {{ font-weight: 600; }}
</style></head>
<body><div id="view"></div>
<form id="form"><div id="status"></div><div id="progress"></div>
{fields}
<label>kind<select id="kind"></select></label>
<label>same certificate as<select id="sameAs"><option value="">none</option></select></label>
<p class="keys">Enter accept or save the correction · Alt+U unreadable · Alt+S same certificate as · Alt+B back</p>
</form>
<script nonce="{nonce}">
const token = new URLSearchParams(location.search).get('token');
const q = (path, name) => path + '?token=' + encodeURIComponent(token) + (name ? '&name=' + encodeURIComponent(name) : '');
const fields = {json.dumps(list(FIELDS))};
let names = [], index = 0, done = new Set(), busy = true;
async function load() {{
  const state = await (await fetch(q('/api/state'))).json();
  names = state.names; index = state.start; done = new Set(state.done);
  document.getElementById('kind').innerHTML = state.kinds.map(k => `<option>${{k}}</option>`).join('');
  document.getElementById('sameAs').innerHTML = '<option value="">none</option>'
    + names.map(n => `<option></option>`).join('');
  [...document.getElementById('sameAs').options].slice(1).forEach((o, i) => {{ o.value = names[i]; o.text = names[i]; }});
  await show();
  busy = false;
}}
async function show() {{
  const progress = document.getElementById('progress');
  progress.textContent = `${{done.size}} of ${{names.length}} answered`;
  const view = document.getElementById('view');
  view.replaceChildren();
  if (index >= names.length) {{ document.getElementById('status').textContent = 'All documents answered.'; return; }}
  const name = names[index];
  document.getElementById('status').textContent = `${{index + 1}}. ${{name}}`;
  const entry = await (await fetch(q('/api/entry', name))).json();
  if (name.toLowerCase().endsWith('.pdf')) {{
    if (!entry.pages) view.textContent = 'The PDF could not be opened.';
    for (let page = 0; page < entry.pages; page++) {{
      const image = document.createElement('img');
      image.src = q('/api/page', name) + '&page=' + page;
      view.append(image);
    }}
  }} else {{
    const image = document.createElement('img');
    image.src = q('/api/file', name);
    view.append(image);
  }}
  fields.forEach(f => document.getElementById(f).value = entry[f] || '');
  document.getElementById('kind').value = entry.kind || 'other';
  document.getElementById('sameAs').value = entry.sameAs || '';
  document.getElementById(fields[0]).focus();
}}
async function save(status) {{
  if (busy || index >= names.length) return;
  busy = true;
  try {{
    const answer = {{ name: names[index], status, kind: document.getElementById('kind').value,
      sameAs: document.getElementById('sameAs').value || null }};
    fields.forEach(f => answer[f] = document.getElementById(f).value);
    const response = await fetch(q('/api/save'), {{ method: 'POST',
      headers: {{ 'Content-Type': 'application/json' }}, body: JSON.stringify(answer) }});
    if (!response.ok) {{ document.getElementById('status').textContent = 'Not saved: check the fields.'; return; }}
    done.add(names[index]); index += 1;
    await show();
  }} finally {{
    busy = false;
  }}
}}
async function back() {{
  if (busy || index === 0) return;
  busy = true;
  try {{ index -= 1; await show(); }} finally {{ busy = false; }}
}}
document.getElementById('form').addEventListener('submit', e => {{ e.preventDefault(); save('labelled'); }});
document.addEventListener('keydown', e => {{
  if (e.key === 'Enter' && e.target.tagName !== 'SELECT') {{ e.preventDefault(); save('labelled'); }}
  else if (e.altKey && e.key.toLowerCase() === 'u') {{ e.preventDefault(); save('unreadable'); }}
  else if (e.altKey && e.key.toLowerCase() === 's') {{ e.preventDefault(); document.getElementById('sameAs').focus(); }}
  else if (e.altKey && e.key.toLowerCase() === 'b') {{ e.preventDefault(); back(); }}
}});
load();
</script></body></html>"""


def main(argv: list[str] | None = None) -> int:
    """Starts the tool and prints its address."""
    parser = argparse.ArgumentParser(description="Labels the private certificates on 127.0.0.1.")
    parser.add_argument("directory", type=Path)
    parser.add_argument("--host", default=LOOPBACK, help="must be 127.0.0.1; any other value is refused")
    args = parser.parse_args(argv)
    if not args.directory.is_dir():
        print("No such directory.", file=sys.stderr)
        return 1
    try:
        server = make_server(args.directory, args.host)
    except ValueError as error:
        print(error, file=sys.stderr)
        return 1
    port = server.server_address[1]
    print(f"{len(server.store.names)} documents. Open http://{LOOPBACK}:{port}/?token={server.token} (Ctrl+C stops)")
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        server.server_close()
    return 0


if __name__ == "__main__":
    sys.exit(main())
