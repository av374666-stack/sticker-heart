"""Browser integration of five local creative input modes; no provider or LINE upload."""
from pathlib import Path
import io
import os
import wave
from PIL import Image
from playwright.sync_api import sync_playwright


def picture(name, color):
    buf = io.BytesIO()
    Image.new("RGB", (32, 32), color).save(buf, format="PNG")
    return {"name": name, "mimeType": "image/png", "buffer": buf.getvalue()}


def original_wave():
    buf = io.BytesIO()
    with wave.open(buf, "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(8000)
        w.writeframes(b"\x01\x01" * 800)
    return list(buf.getvalue())


def confirm_plan(page):
    page.locator("#briefConfirm").click()
    assert page.locator("#creativeOptions").is_visible()
    page.locator("#planAccept").click()
    assert page.evaluate("window.stickerCreativeDraft?.state") == "confirmed_local_draft"


def main():
    with sync_playwright() as p:
        options = {"executable_path": os.environ["CHROMIUM_EXECUTABLE"]} if os.environ.get("CHROMIUM_EXECUTABLE") else {}
        browser = p.chromium.launch(**options)
        page = browser.new_page(viewport={"width": 390, "height": 844}, is_mobile=True, has_touch=True)
        page.on("dialog", lambda d: d.accept())
        errors, external = [], []
        page.on("pageerror", lambda e: errors.append(str(e)))
        page.on("request", lambda request: external.append(request.url) if request.url.startswith(("http://", "https://")) else None)
        page.goto(Path("index.html").resolve().as_uri())
        page.evaluate("document.querySelector('#create').open=true")
        page.locator("#briefText").fill("24張 國風漫畫！Bad ㄋㄟ！")
        page.locator("#extraInstruction").fill("保留原始筆跡")
        page.locator("#referenceFiles").set_input_files(picture("selected.png", "blue"))
        page.locator("#referenceCamera").set_input_files(picture("camera.png", "red"))
        page.wait_for_function("window.getCreativeReferences().length === 2 && !window.creativeReferencesBusy()")
        page.locator("#handwritingOpen").click()
        canvas = page.locator("#handwritingCanvas")
        canvas.scroll_into_view_if_needed()
        box = canvas.bounding_box()
        page.mouse.move(box["x"] + box["width"] * .2, box["y"] + box["height"] * .2)
        page.mouse.down()
        page.mouse.move(box["x"] + box["width"] * .5, box["y"] + box["height"] * .5, steps=4)
        page.mouse.up()
        page.wait_for_function("window.getCaseInk().length === 1")
        audio = original_wave()
        page.evaluate("(data)=>window.restoreCaseOriginalAudio(new Blob([new Uint8Array(data)],{type:'audio/wav'}))", audio)
        page.wait_for_function("document.querySelector('#quickCaseStatus').textContent.includes('原音 已保留')")
        confirm_plan(page)
        data = page.evaluate("""async()=>{const p=window.stickerCreativeDraft;return {
          schema:p.schema, brief:p.brief, count:p.count, sources:p.inputs.references.map(r=>r.source).sort(),
          bytes:Array.from(new Uint8Array(await p.inputs.originalAudio.arrayBuffer())), ink:p.inputs.ink.length,
          frozen:Object.isFrozen(p.inputs)&&Object.isFrozen(p.inputs.ink[0][0]),
          refs:p.referenceAssets.length, noExternal:p.state==='confirmed_local_draft'
        }}""")
        assert data["schema"] == 2 and data["count"] == 24
        assert data["brief"] == "24張 國風漫畫！Bad ㄋㄟ！\n保留原始筆跡"
        assert data["sources"] == ["camera", "image"] and data["refs"] == 2
        assert data["bytes"] == audio and data["ink"] == 1 and data["frozen"] and data["noExternal"]
        # A later handwriting update invalidates the confirmed draft, without losing the other inputs.
        page.evaluate("window.restoreCaseInk([[[10,20],[30,40]]])")
        assert page.evaluate("window.stickerCreativeDraft===undefined")
        assert page.evaluate("window.getCreativeReferences().length === 2 && !!window.getCaseOriginalAudio()")
        page.locator("#handwritingExport").click()
        page.wait_for_function("window.getCreativeReferences().some(r=>r.source==='ink') && !window.creativeReferencesBusy()")
        confirm_plan(page)
        page.evaluate("window.restoreCaseOriginalAudio(null)")
        page.wait_for_function("window.stickerCreativeDraft===undefined")
        page.evaluate("(data)=>window.restoreCaseOriginalAudio(new Blob([new Uint8Array(data)],{type:'audio/wav'}))", audio)
        page.wait_for_function("document.querySelector('#quickCaseStatus').textContent.includes('原音 已保留')")
        # Private persistence includes provenance, original audio and editable raw strokes.
        page.evaluate("document.querySelector('#saveCase').click()")
        page.wait_for_function("document.querySelector('#briefStatus').textContent.includes('完整案件已儲存')")
        page.reload()
        page.evaluate("document.querySelector('#create').open=true;document.querySelector('#restoreCase').click()")
        page.wait_for_function("document.querySelector('#briefStatus').textContent.includes('完整案件已恢復')")
        assert page.evaluate("window.getCreativeReferences().map(r=>r.source).sort()") == ["camera", "image", "ink"]
        assert page.evaluate("window.getCaseInk()") == [[[10, 20], [30, 40]]]
        assert page.evaluate("async()=>Array.from(new Uint8Array(await window.getCaseOriginalAudio().arrayBuffer()))") == audio
        # Ink-only and audio-only cases must also reach the draft; empty case cannot.
        page.locator("#briefText").fill("")
        page.locator("#extraInstruction").fill("")
        page.evaluate("async()=>{await window.restoreCreativeReferences([]);window.restoreCaseOriginalAudio(null)}")
        page.wait_for_function("document.querySelector('#quickCaseStatus').textContent.includes('原音 無')")
        confirm_plan(page)
        assert page.evaluate("window.stickerCreativeDraft.inputs.ink.length===1")
        page.evaluate("window.restoreCaseInk([])")
        page.locator("#briefConfirm").click()
        assert page.locator("#creativeOptions").is_hidden()
        assert page.evaluate("window.stickerCreativeDraft===undefined")
        page.evaluate("(data)=>window.restoreCaseOriginalAudio(new Blob([new Uint8Array(data)],{type:'audio/wav'}))", audio)
        page.wait_for_function("document.querySelector('#quickCaseStatus').textContent.includes('原音 已保留')")
        confirm_plan(page)
        assert page.evaluate("window.stickerCreativeDraft.inputs.originalAudio.size > 0")
        # Direct speech over the limit preserves the entire original plus pending text.
        page.evaluate("""()=>{window.SpeechRecognition=class {
          start(){window.directFixtureSpeech=this} stop(){this.onend()} 
        };window.webkitSpeechRecognition=window.SpeechRecognition}""")
        page.locator("#briefText").fill("原" * 1999)
        page.locator("#briefMic").click()
        page.evaluate("window.directFixtureSpeech.onresult({results:[[{transcript:'完整語音'}]]});window.directFixtureSpeech.onend()")
        assert page.locator("#briefText").input_value() == "原" * 1999
        assert page.locator("#briefSpeechPending").input_value() == "完整語音"
        page.locator("#briefConfirm").click()
        assert page.locator("#creativeOptions").is_hidden()
        page.locator("#briefText").fill("保留原文")
        page.locator("#briefSpeechMerge").click()
        assert page.locator("#briefText").input_value() == "保留原文 完整語音"
        confirm_plan(page)
        assert not errors, errors
        assert not external, external
        browser.close()
    print("Five-modal local draft, zero-loss overflow, provenance, invalidation and private persistence verified.")


if __name__ == "__main__":
    main()
