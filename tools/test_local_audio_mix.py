"""Synthetic, rights-free sound fixtures verify actual local WAV render and download on mobile browser."""
from pathlib import Path
from playwright.sync_api import sync_playwright
import array, io, math, os, wave

def tone(hz, seconds=0.5, rate=24000):
    buf=io.BytesIO()
    pcm=array.array('h',(int(9000*math.sin(2*math.pi*hz*i/rate)) if hz else 0 for i in range(round(seconds*rate))))
    if os.sys.byteorder!='little': pcm.byteswap()
    with wave.open(buf,'wb') as w:
        w.setnchannels(1);w.setsampwidth(2);w.setframerate(rate);w.writeframes(pcm.tobytes())
    return {'name': f'tone-{hz}.wav','mimeType':'audio/wav','buffer':buf.getvalue()}

def run():
    with sync_playwright() as p:
        opt={'executable_path':os.environ['CHROMIUM_EXECUTABLE']} if os.environ.get('CHROMIUM_EXECUTABLE') else {}
        browser=p.chromium.launch(**opt)
        page=browser.new_page(viewport={'width':360,'height':800},is_mobile=True,has_touch=True,accept_downloads=True)
        errors=[]
        page.on('pageerror',lambda e:errors.append(str(e)))
        page.goto((Path(__file__).resolve().parents[1]/'index.html').as_uri())
        page.locator('#guideStart').click();page.locator('#guideMute').click()
        for answer in ('合成音訊測試','多聲軌','預聽匯出'):
            page.locator('#guideAnswer').fill(answer);page.locator('#guideNext').click()
        assert page.locator('#creativeOptions').is_visible()
        page.locator('#localMix summary').click()
        page.locator('#mixFiles').set_input_files([tone(440),tone(660)])
        page.locator('#mixRender').click()
        assert '確認授權' in page.locator('#mixStatus').inner_text()
        assert page.locator('#mixExport').is_disabled()
        page.locator('#mixRights').check()
        page.locator('#mixOffset1').fill('0.2')
        page.locator('#mixRender').click()
        page.wait_for_function("!document.querySelector('#mixExport').disabled",timeout=15000)
        assert '已驗證 2 軌' in page.locator('#mixStatus').inner_text()
        with page.expect_download() as info:page.locator('#mixExport').click()
        with wave.open(str(info.value.path()),'rb') as w:
            assert w.getnchannels()==1 and w.getsampwidth()==2
            rate=w.getframerate();n=w.getnframes();assert abs(n/rate-0.7)<0.01
            pcm=array.array('h',w.readframes(n))
        if os.sys.byteorder!='little':pcm.byteswap()
        assert 100<max(map(abs,pcm))<=int(0.951*32767)
        # Both tracks must contribute actual frequencies in their overlap.
        overlap=pcm[round(rate*0.23):round(rate*0.47)]
        for hz in (440,660):
            re=sum(v*math.cos(2*math.pi*hz*i/rate) for i,v in enumerate(overlap));im=sum(v*math.sin(2*math.pi*hz*i/rate) for i,v in enumerate(overlap))
            assert math.hypot(re,im)/len(overlap)>100, hz
        page.locator('#mixRights').uncheck();assert page.locator('#mixExport').is_disabled()
        page.locator('#mixFiles').set_input_files(tone(0));page.locator('#mixRights').check();page.locator('#mixRender').click()
        page.wait_for_function("document.querySelector('#mixStatus').textContent.includes('無有效聲音')",timeout=15000)
        assert page.locator('#mixExport').is_disabled()
        assert not errors,errors
        browser.close()
    print('Real browser mix, two-tone WAV decode, duration, level, rights and silent-output rejection passed.')
if __name__=='__main__':run()
