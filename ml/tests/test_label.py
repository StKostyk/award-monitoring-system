"""AC-2.3 and AC-2.5: the labelling tool binds to 127.0.0.1 only, asks for its token and saves atomically."""

import http.client
import io
import json
import threading

import pypdfium2 as pdfium
import pytest

import label


@pytest.fixture
def private_dir(tmp_path):
    for person, files in (("P1", ("a.jpg", "b.png")), ("P2", ("c.pdf",))):
        (tmp_path / person).mkdir()
        for name in files:
            (tmp_path / person / name).write_bytes(b"\x89 not really an image")
    (tmp_path / "loose.jpg").write_bytes(b"outside the person dirs")
    (tmp_path / "Photos").mkdir()
    (tmp_path / "Photos" / "d.jpg").write_bytes(b"not a person dir")
    (tmp_path / "ml").mkdir()
    (tmp_path / "ml" / "rows.jsonl").write_text(json.dumps(
        {"document": "P1/a.jpg", "field": "titleUk", "found": True, "value": "Подяка"}, ensure_ascii=False),
        encoding="utf-8")
    return tmp_path


@pytest.fixture
def server(private_dir):
    instance = label.make_server(private_dir, token="secret-token")
    thread = threading.Thread(target=instance.serve_forever, daemon=True)
    thread.start()
    yield instance
    instance.shutdown()
    instance.server_close()


def call(server, method, path, body=None, host=None):
    port = server.server_address[1]
    connection = http.client.HTTPConnection("127.0.0.1", port, timeout=5)
    headers = {"Host": host or f"127.0.0.1:{port}"}
    payload = None
    if body is not None:
        payload = json.dumps(body, ensure_ascii=False).encode("utf-8")
        headers["Content-Type"] = "application/json"
    connection.request(method, path, body=payload, headers=headers)
    response = connection.getresponse()
    data = response.read()
    connection.close()
    return response.status, data


def answer(name, **changes):
    return {"name": name, "status": "labelled", "kind": "university", "sameAs": None, "titleUk": "Подяка",
            "awardingOrganization": "Вчена рада", "awardDate": "2024-01-02", **changes}


@pytest.mark.parametrize("host", ["0.0.0.0", "", "localhost", "::", "192.168.0.10"])
def test_ac25_refuses_to_bind_to_anything_but_loopback(private_dir, host):
    with pytest.raises(ValueError):
        label.make_server(private_dir, host=host)
    assert label.main([str(private_dir), "--host", host]) == 1


def test_ac23_binds_to_loopback_on_a_random_port(server):
    host, port = server.server_address[:2]
    assert host == "127.0.0.1"
    assert port > 0


@pytest.mark.parametrize("path", ["/", "/?token=wrong", "/api/state", "/api/file?name=P1/a.jpg&token="])
def test_ac23_requests_without_the_token_are_refused(server, path):
    assert call(server, "GET", path)[0] == 403


def test_ac23_another_host_header_is_refused(server):
    assert call(server, "GET", "/?token=secret-token", host="evil.example:80")[0] == 403


def test_ac23_lists_documents_of_the_person_dirs_only(server):
    status, data = call(server, "GET", "/api/state?token=secret-token")
    state = json.loads(data)
    assert status == 200
    assert state["names"] == ["P1/a.jpg", "P1/b.png", "P2/c.pdf"]
    assert state["start"] == 0


def test_ac23_page_and_files_are_served_with_the_token(server):
    status, page = call(server, "GET", "/?token=secret-token")
    assert status == 200
    assert b"Alt+U unreadable" in page
    assert call(server, "GET", "/api/file?token=secret-token&name=P1/a.jpg")[0] == 200
    assert call(server, "GET", "/api/file?token=secret-token&name=loose.jpg")[0] == 404
    assert call(server, "GET", "/api/file?token=secret-token&name=../../etc/passwd")[0] == 404


def test_ac4_pdf_pages_are_rendered_as_png_on_the_server(server, private_dir):
    document = pdfium.PdfDocument.new()
    for _ in range(2):
        document.new_page(200, 300)
    buffer = io.BytesIO()
    document.save(buffer)
    (private_dir / "P2" / "c.pdf").write_bytes(buffer.getvalue())
    entry = json.loads(call(server, "GET", "/api/entry?token=secret-token&name=P2/c.pdf")[1])
    assert entry["pages"] == 2
    status, data = call(server, "GET", "/api/page?token=secret-token&name=P2/c.pdf&page=1")
    assert status == 200
    assert data.startswith(b"\x89PNG")
    assert call(server, "GET", "/api/page?token=secret-token&name=P2/c.pdf&page=2")[0] == 404
    assert call(server, "GET", "/api/page?token=secret-token&name=P2/c.pdf&page=x")[0] == 404
    assert call(server, "GET", "/api/page?token=secret-token&name=P1/a.jpg&page=0")[0] == 404
    assert call(server, "GET", "/api/page?name=P2/c.pdf&page=0")[0] == 403
    statuses = []
    threads = [threading.Thread(target=lambda n=n: statuses.append(
        call(server, "GET", f"/api/page?token=secret-token&name=P2/c.pdf&page={n % 2}")[0])) for n in range(8)]
    for thread in threads:
        thread.start()
    for thread in threads:
        thread.join()
    assert statuses == [200] * 8


def test_ac4_a_pdf_the_renderer_cannot_open_gives_404_and_zero_pages(server):
    entry = json.loads(call(server, "GET", "/api/entry?token=secret-token&name=P2/c.pdf")[1])
    assert entry["pages"] == 0
    assert call(server, "GET", "/api/page?token=secret-token&name=P2/c.pdf&page=0")[0] == 404


def test_ac4_images_have_one_page_and_no_embed_remains(server):
    entry = json.loads(call(server, "GET", "/api/entry?token=secret-token&name=P1/a.jpg")[1])
    assert entry["pages"] == 1
    assert b"embed" not in call(server, "GET", "/?token=secret-token")[1]


def test_ac23_engine_fields_are_prefilled(server):
    entry = json.loads(call(server, "GET", "/api/entry?token=secret-token&name=P1/a.jpg")[1])
    assert entry["titleUk"] == "Подяка"
    assert entry["awardDate"] == ""
    assert entry["saved"] is False


def test_ac23_save_writes_truth_and_resumes(server, private_dir):
    assert call(server, "POST", "/api/save?token=secret-token", answer("P1/a.jpg"))[0] == 200
    assert call(server, "POST", "/api/save?token=secret-token",
                answer("P1/b.png", status="unreadable", sameAs="P1/a.jpg"))[0] == 200
    truth = json.loads((private_dir / "truth.json").read_text(encoding="utf-8"))
    assert truth["P1/a.jpg"]["awardingOrganization"] == "Вчена рада"
    assert truth["P1/b.png"] == {"status": "unreadable", "kind": "university", "sameAs": "P1/a.jpg",
                                 "titleUk": None, "awardingOrganization": None, "awardDate": None}
    assert not list(private_dir.glob("*.tmp"))
    assert label.Store(private_dir).first_open() == 2


@pytest.mark.parametrize("bad", [answer("loose.jpg"), answer("P1/a.jpg", status="maybe"),
                                 answer("P1/a.jpg", kind="secret"), answer("P1/a.jpg", sameAs="P1/a.jpg"),
                                 answer("P1/a.jpg", sameAs="P9/x.jpg"), ["not", "an", "object"]])
def test_ac23_invalid_answers_are_refused_and_nothing_is_saved(server, private_dir, bad):
    assert call(server, "POST", "/api/save?token=secret-token", bad)[0] == 400
    assert not (private_dir / "truth.json").exists()


def test_ac23_malformed_content_length_is_refused(server):
    port = server.server_address[1]
    connection = http.client.HTTPConnection("127.0.0.1", port, timeout=5)
    connection.putrequest("POST", "/api/save?token=secret-token", skip_host=True)
    connection.putheader("Host", f"127.0.0.1:{port}")
    connection.putheader("Content-Type", "application/json")
    connection.putheader("Content-Length", "abc")
    connection.endheaders()
    response = connection.getresponse()
    assert response.status == 400
    connection.close()


def test_ac23_save_without_token_is_refused(server, private_dir):
    assert call(server, "POST", "/api/save", answer("P1/a.jpg"))[0] == 403
    assert not (private_dir / "truth.json").exists()


def test_ac23_failed_write_keeps_the_previous_truth(private_dir, monkeypatch):
    store = label.Store(private_dir)
    store.save(answer("P1/a.jpg"))
    before = (private_dir / "truth.json").read_text(encoding="utf-8")

    def broken(*_):
        raise OSError("disk full")

    monkeypatch.setattr(label.os, "replace", broken)
    with pytest.raises(OSError):
        store.save(answer("P1/b.png"))
    assert (private_dir / "truth.json").read_text(encoding="utf-8") == before
