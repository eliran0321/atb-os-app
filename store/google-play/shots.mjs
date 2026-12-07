// התמונות לדף ב-Google Play: צילומי טלפון 1080x1920 (9:16), גרפיקת כותרת 1024x500
// והאייקון 512x512. אותה מסגרת ואותה כניסה של הצילומים לאפל (../frame.mjs,
// ../atb-os.mjs), במידות ובכללים של גוגל: PNG של 24 ביט בלי שקיפות, כיתוב עד 20%
// מהתמונה, בלי מסגרת של מכשיר. מסכי הכניסה ועמודי הדוגמה בלבד.
// רץ גם מול האתר החי, בצפייה בלבד: כל בקשה שאינה קריאה נחסמת בדפדפן.
// הרצה: ATB_OS_URL=https://atb-os.all4fun.co.il node store/google-play/shots.mjs [חלק משם של צילום]
// ATB_OS_IP: כתובת השרת, כשהרשת חוסמת את השם (סינון תכנים של ספק)
import { copyFileSync, mkdirSync, readFileSync, statSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { dirname, join } from 'node:path'
import { fileURLToPath } from 'node:url'
import { BASE, chromium, login } from '../atb-os.mjs'
import { frameHtml } from '../frame.mjs'
import { SHOTS } from './he.mjs'

const OUT = dirname(fileURLToPath(import.meta.url))
const RAW = join(tmpdir(), 'atb-play-raw')
mkdirSync(RAW, { recursive: true })
const only = process.argv[2]
const HOST = new URL(BASE).hostname

// הבד 360x640 כפול 3 = 1080x1920. vw/vh: המסך שמצולם. fw: רוחב המסך על הבד.
// top: גובה הכיתוב, 120 מתוך 640 = 18.75% (גוגל: עד 20%). bz 0: בלי מסגרת מכשיר
const DEV = { cw: 360, ch: 640, dpr: 3, vw: 360, vh: 640, sb: 22, bi: 16, fw: 282, bz: 0, r: 22, top: 120, h1: 30, p: 15 }
DEV.fh = Math.round((DEV.fw * DEV.vh) / DEV.vw)
const K = DEV.fw / DEV.vw
// המסגרת נבנתה לאייפון. כאן: שעה ניטרלית, פס שעה בגודל של המסך המוקטן, ופס ניווט
// תחתון אחיד בצבע של האפליקציה באנדרואיד (navigationColor ב-twa-manifest.json)
const android = (html) =>
  html
    .replace('9:41', '12:00')
    .replace('</style>', '.sb{font-size:11.5px;padding:0 16px 0 18px}.sb svg{height:9px;width:auto}.hs{background:#2a1247!important}.hi{width:92px;height:4px;bottom:5px}</style>')

/** דף במידות של טלפון, לקריאה בלבד: כל בקשה שאינה GET נחסמת ונרשמת (נתיב בלבד) */
async function open(browser, jar, path, { height, wait = 2000 }) {
  const ctx = await browser.newContext({
    viewport: { width: DEV.vw, height },
    deviceScaleFactor: DEV.dpr,
    locale: 'he-IL',
    timezoneId: 'Asia/Jerusalem',
    isMobile: true,
    hasTouch: true,
  })
  await ctx.addCookies([...jar].map(([name, value]) => ({ name, value, domain: HOST, path: '/' })))
  const blocked = new Set()
  await ctx.route('**/*', (route) => {
    const q = route.request()
    if (['GET', 'HEAD', 'OPTIONS'].includes(q.method())) return route.continue()
    blocked.add(q.method() + ' ' + new URL(q.url()).pathname)
    return route.abort()
  })
  const page = await ctx.newPage()
  const res = await page.goto(BASE + path, { waitUntil: 'networkidle', timeout: 120000 }).catch(() => null)
  await page.waitForTimeout(wait)
  return { ctx, page, status: res?.status(), blocked: [...blocked] }
}

/** המידות וסוג הצבע מתוך הכותרת של קובץ PNG (2 = 24 ביט בלי שקיפות, 6 = 32 ביט עם שקיפות) */
function png(file) {
  const b = readFileSync(file)
  return { w: b.readUInt32BE(16), h: b.readUInt32BE(20), depth: b[24], color: b[25], kb: Math.ceil(statSync(file).size / 1024) }
}
function expect(file, w, h, color, maxKb) {
  const i = png(join(OUT, file))
  const ok = i.w === w && i.h === h && i.depth === 8 && i.color === color && i.kb <= maxKb
  console.log(ok ? 'תקין' : 'לא תקין', file, `${i.w}x${i.h}`, `${i.depth * (i.color === 6 ? 4 : 3)} ביט`, `${i.kb}KB`)
  if (!ok) process.exitCode = 1
}

async function shoot(browser, html, width, height, dpr, file) {
  const ctx = await browser.newContext({ viewport: { width, height }, deviceScaleFactor: dpr })
  const page = await ctx.newPage()
  await page.setContent(html, { waitUntil: 'networkidle' })
  await page.evaluate(() => document.fonts.ready)
  const heebo = await page.evaluate(() => document.fonts.check('900 30px Heebo'))
  await page.screenshot({ path: join(OUT, file) })
  await ctx.close()
  return heebo
}

const data = (name) => 'data:image/png;base64,' + readFileSync(join(RAW, `${name}.png`)).toString('base64')

const featureHtml = (a, b) => `<!doctype html><html lang="he" dir="rtl"><head><meta charset="utf-8">
<link href="https://fonts.googleapis.com/css2?family=Heebo:wght@500;800;900&display=block" rel="stylesheet">
<style>
*{box-sizing:border-box;margin:0}
html,body{width:1024px;height:500px;overflow:hidden}
body{position:relative;font-family:Heebo,'Segoe UI',sans-serif;color:#fff;background:#3a1670;
 background-image:radial-gradient(44rem 30rem at 100% 0%,rgba(139,92,246,.8),transparent 70%),radial-gradient(40rem 30rem at 0% 100%,rgba(124,58,237,.75),transparent 70%)}
.txt{position:absolute;right:88px;top:0;bottom:0;width:450px;display:flex;flex-direction:column;justify-content:center}
.bar{width:64px;height:8px;border-radius:9px;background:#d7fb00;margin-bottom:22px}
h1{font-size:50px;line-height:1.12;font-weight:900;letter-spacing:-.01em;white-space:nowrap}
p{font-size:23px;line-height:1.3;font-weight:500;color:#dccdff;margin-top:16px;white-space:nowrap}
.card{position:absolute;width:212px;border-radius:22px;overflow:hidden;background:#fff;box-shadow:0 0 0 2px rgba(255,255,255,.16),0 30px 70px rgba(8,2,20,.6)}
.card img{display:block;width:100%}
.a{left:86px;top:62px;transform:rotate(-7deg)}
.b{left:254px;top:106px;transform:rotate(5deg)}
</style></head><body>
<div class="card a"><img src="${a}"></div><div class="card b"><img src="${b}"></div>
<div class="txt"><div class="bar"></div><h1>השוברים והאירועים<br>שלך ב-ATB</h1><p>ברקוד בקבלה, דף האירוע והצעת מחיר</p></div>
</body></html>`

const shots = SHOTS.filter((s) => !only || s.name.includes(only))
const { jar, logout } = shots.some((s) => !s.anon) ? await login() : { jar: new Map(), logout: async () => {} }
const browser = await chromium.launch(
  process.env.ATB_OS_IP ? { args: [`--host-resolver-rules=MAP ${HOST} ${process.env.ATB_OS_IP}`] } : {},
)
try {
  for (const s of shots) {
    const height = Math.round(DEV.vh - DEV.bi - DEV.sb / K)
    const { ctx, page, status, blocked } = await open(browser, s.anon ? new Map() : jar, s.path, { height, wait: s.wait })
    const text = await page.evaluate(() => document.body.innerText)
    await page.screenshot({ path: join(RAW, `${s.name}.png`) })
    await ctx.close()
    const heebo = await shoot(browser, android(frameHtml({ ...s, img: data(s.name), dev: DEV })), DEV.cw, DEV.ch, DEV.dpr, `phone-${s.name}.png`)
    // עמוד ריק, 404 או גופן שלא נטען מצולמים כאילו הכול תקין: לבדוק כאן. המספרים
    // שבדף מודפסים כדי לוודא שאין בו טלפון של אדם אמיתי
    const phones = [...new Set(text.match(/0\d{1,2}[- ]?\d{3}[- ]?\d{4}/g) || [])]
    console.log(s.name, 'status', status, 'text', text.length, 'heebo', heebo, 'phones', phones.join(' ') || '-', 'blocked', blocked.join(', ') || '-')
  }
  if (!only) {
    await shoot(browser, featureHtml(data('2-vouchers'), data('3-event')), 1024, 500, 1, 'feature-1024x500.png')
    copyFileSync(join(OUT, '../../android/store_icon.png'), join(OUT, 'icon-512.png'))
  }
} finally {
  await browser.close()
  await logout().catch(() => {})
}

// המידות של כל קובץ שנוצר, מול מה שגוגל דורשת
for (const s of shots) expect(`phone-${s.name}.png`, 1080, 1920, 2, 8192)
if (!only) {
  expect('feature-1024x500.png', 1024, 500, 2, 15360)
  expect('icon-512.png', 512, 512, 6, 1024)
}
