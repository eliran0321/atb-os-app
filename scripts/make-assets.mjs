// האייקון ומסך הפתיחה של אפליקציית האייפון, מתוך נכסי המותג של המערכת.
// הרצה: node scripts/make-assets.mjs <תיקיית ATB-OS>
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs'
import { createRequire } from 'node:module'
import { join } from 'node:path'

const atbOs = process.argv[2]
if (!atbOs) throw new Error('usage: node scripts/make-assets.mjs <ATB-OS dir>')
const sharp = createRequire(join(atbOs, 'package.json'))('sharp')
const INK = '#2a1247'
const assets = 'ios/App/App/Assets.xcassets'

// האייקון: 1024 בלי שקיפות (אפל דוחה אייקון עם ערוץ אלפא)
await sharp(join(atbOs, 'public/icon-512.png'))
  .resize(1024, 1024, { kernel: 'lanczos3' })
  .flatten({ background: INK })
  .png()
  .toFile(`${assets}/AppIcon.appiconset/AppIcon-512@2x.png`)

// מסך הפתיחה: דיו עם הלוגו במרכז. התמונה ריבועית ונחתכת לפי המסך, ולכן
// הלוגו צר מספיק כדי להישאר שלם גם בטלפון עומד
const logo = await sharp(join(atbOs, 'public/brand/atb-logo-yellow.png'))
  .resize({ width: 720 })
  .png()
  .toBuffer()
const splash = await sharp({
  create: { width: 2732, height: 2732, channels: 3, background: INK },
})
  .composite([{ input: logo, gravity: 'centre' }])
  .png()
  .toBuffer()
for (const name of ['splash-2732x2732.png', 'splash-2732x2732-1.png', 'splash-2732x2732-2.png'])
  await sharp(splash).toFile(`${assets}/Splash.imageset/${name}`)

// המסך שמכסה את השניות הראשונות (LaunchCurtain ב-SceneDelegate.swift): הלוגו
// והפיל כתמונות נפרדות, כדי שאפשר יהיה להזיז אותם. הלוגו באותו רוחב כמו במסך
// הפתיחה, כי הוא מתחיל בדיוק מהמקום ומהגודל שלו שם. קובץ אחד לכל גודל מסך
function imageset(name, file) {
  mkdirSync(`${assets}/${name}.imageset`, { recursive: true })
  writeFileSync(
    `${assets}/${name}.imageset/Contents.json`,
    `${JSON.stringify(
      {
        images: [
          { idiom: 'universal', filename: file, scale: '1x' },
          { idiom: 'universal', scale: '2x' },
          { idiom: 'universal', scale: '3x' },
        ],
        info: { version: 1, author: 'xcode' },
      },
      null,
      2,
    )}
`,
  )
  return `${assets}/${name}.imageset/${file}`
}
await sharp(logo).toFile(imageset('Logo', 'logo.png'))
await sharp(join(atbOs, 'public/brand/atb-elephant.webp'))
  .png({ compressionLevel: 9 })
  .toFile(imageset('Elephant', 'elephant.png'))

// אנדרואיד: אותן שתי תמונות לווילון של השניות הראשונות (LaunchCurtain.java),
// והלוגו של מסך הפתיחה של המכשיר. המכשיר מותח את התמונה על ריבוע של 288dp
// ומציג ממנו עיגול של 192dp, ולכן הלוגו יושב במרכז של ריבוע שקוף ותופס ממנו
// 150 מתוך 288: זה הרוחב שהווילון מתחיל ממנו (LAUNCH_LOGO_WIDTH), ובאלכסון הוא
// נכנס כולו בעיגול. מידה קבועה ב-dp בתוך layer-list לא עובדת כאן: המכשיר מגדיל
// אותה פי 1.2 והלוגו נחתך
const res = 'android/app/src/main/res/drawable-nodpi'
mkdirSync(res, { recursive: true })
await sharp(logo).toFile(`${res}/launch_logo.png`)
await sharp(join(atbOs, 'public/brand/atb-elephant.webp'))
  .png({ compressionLevel: 9 })
  .toFile(`${res}/launch_elephant.png`)
const canvas = 1152 // 288dp בצפיפות הגבוהה ביותר (4x)
await sharp({
  create: { width: canvas, height: canvas, channels: 4, background: { r: 0, g: 0, b: 0, alpha: 0 } },
})
  .composite([
    {
      input: await sharp(logo).resize({ width: Math.round((canvas * 150) / 288) }).png().toBuffer(),
      gravity: 'centre',
    },
  ])
  .png({ compressionLevel: 9 })
  .toFile(`${res}/splash_logo.png`)

// הדף "אין חיבור" (www/offline.html): הלוגו בתוך הדף עצמו ולא כקובץ לידו. במעטפת
// של האנדרואיד רק הדף הזה מוגש מתוך האפליקציה כשאין רשת, וקובץ שהוא מפנה אליו
// מתבקש מהרשת ולא מגיע. 380 פיקסלים: פי שניים מהרוחב שהוא מוצג בו
const offline = 'www/offline.html'
const inline = await sharp(logo).resize({ width: 380 }).png({ palette: true, compressionLevel: 9 }).toBuffer()
const page = readFileSync(offline, 'utf8')
const tag = /<img src="[^"]*" alt="ATB" \/>/
if (!tag.test(page)) throw new Error(`${offline}: the logo tag was not found`)
writeFileSync(offline, page.replace(tag, `<img src="data:image/png;base64,${inline.toString('base64')}" alt="ATB" />`))

const icon = await sharp(`${assets}/AppIcon.appiconset/AppIcon-512@2x.png`).metadata()
console.log('icon', `${icon.width}x${icon.height}`, 'alpha', icon.hasAlpha, '| splash', splash.length, 'bytes', '| offline logo', inline.length, 'bytes')
