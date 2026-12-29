"""Optional mobile renderer smoke test. Run after :app:extractTerminalRenderer with Playwright installed."""
import base64
from pathlib import Path
import shutil

from playwright.sync_api import sync_playwright


APP = Path(__file__).resolve().parents[1] / "app"


def asset(route):
    name = route.request.url.split("/")[-1]
    for folder in ("src/main/assets", "build/generated/terminalAssets"):
        path = APP / folder / "terminal" / name
        if path.is_file():
            route.fulfill(path=path)
            return
    route.abort()


def check(page):
    page.add_init_script("""
        window.events = [];
        window.Host = {
            openLink: url => events.push(["link", url]),
            ready: () => events.push("ready"),
            written: () => events.push("written"),
            input: value => events.push(["input", value]),
            binary: data => events.push(["binary", data]),
            resize: (cols, rows) => events.push(["resize", cols, rows])
        };
    """)
    page.route("**/*", asset)
    page.goto("https://terminal.invalid/index.html")
    assert "ready" in page.evaluate("events")

    def write(data):
        page.evaluate("""async data => {
            events.length = 0;
            await new Promise(resolve => {
                Host.written = resolve;
                render(data);
            });
        }""", base64.b64encode(data).decode())

    write(b"abc\rX\x1b[6n")
    assert page.evaluate("visibleText()") == "Xbc"
    assert ["input", "\x1b[1;2R"] in page.evaluate("events")
    write(b"\x1b[?1049h\x1b[H\x1b[2J\x1b[?1h")
    arabic = "سلام".encode()
    write(arabic[:1])
    write(arabic[1:])
    assert page.evaluate("visibleText()") == "سلام"
    page.touchscreen.tap(70, 40)
    assert page.evaluate("document.activeElement.tagName") == "TEXTAREA"
    page.keyboard.type("abc")
    page.keyboard.insert_text("تجربة")
    page.evaluate("""() => {
        for (const k of ["ArrowUp", "ArrowRight", "Tab", "Escape", "Enter", "Backspace"]) key(k);
    }""")
    data = "".join(value for kind, value in page.evaluate("events") if kind == "input")
    assert data == "abcتجربة\x1bOA\x1bOC\t\x1b\r\x7f", repr(data)

    page.set_viewport_size({"width": 340, "height": 220})
    page.wait_for_timeout(300)
    assert any(e[0] == "resize" and e[2] < 20 for e in page.evaluate("events"))
    write(b"\x1b[?1000h\x1b[?1006h")
    page.touchscreen.tap(90, 40)
    page.wait_for_timeout(300)
    clicks = [v for kind, v in page.evaluate("events") if kind == "input" and v.startswith("\x1b[<0;")]
    assert [v[-1] for v in clicks] == ["M", "m"]
    write(b"\x1b[?1049l")
    assert page.evaluate("visibleText()") == "Xbc"
    url = "https://example.org/" + "a" * 50 + "?b=1&c=2"
    write(b"\x1b[2J\x1b[H" + url.encode() + b"\r\n<em>plain</em>")
    page.evaluate("showCopyMode()")
    assert page.locator("#copy a").text_content() == url
    assert not page.locator("#copy em").count()
    page.locator("#copy a").tap()
    assert ["link", url] in page.evaluate("events")
    page.evaluate("window.getSelection().selectAllChildren(document.getElementById('copy'))")
    assert url in page.evaluate("window.getSelection().toString()")
    page.evaluate("hideCopyMode()")
    assert not page.locator("#copy").is_visible()


if __name__ == "__main__":
    with sync_playwright() as driver:
        browser = driver.chromium.launch(executable_path=shutil.which("chromium"))
        check(browser.new_page(viewport={"width": 390, "height": 510}, is_mobile=True, has_touch=True))
        browser.close()
    print("Terminal rendering, input, touch and resize passed")
