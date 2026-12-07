// הטקסטים של דף האפליקציה ב-Google Play (עברית), מהטקסטים של אפל (../he.mjs).
// המגבלות של גוגל: שם עד 30, תיאור קצר עד 80, תיאור מלא עד 4000, טקסט חלופי
// לתמונה עד 140. הרצה ישירה סופרת את האורכים, נעצרת על חריגה, וכותבת את texts.md
// להעתקה: node store/google-play/he.mjs
import { writeFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { DEMO_PHONE, LISTING } from '../he.mjs'

export const NAME = 'ATB-OS באולינג'
// בלי נקודה בסוף: גוגל מבקשת נקודה רק כשיש יותר ממשפט אחד
export const SHORT = LISTING.promotionalText.replace(/\.$/, '')
export const FULL = LISTING.description.replace('כניסה בזיהוי פנים', 'כניסה בטביעת אצבע או בזיהוי פנים')

export const FEATURE_ALT = 'השוברים, דף האירוע והצעת המחיר של ATB באולינג, כפי שהם נראים באפליקציה'

// צילומי הטלפון, לפי הסדר בדף החנות. title ו-sub: הכיתוב שעל התמונה. alt: הטקסט
// החלופי שמדביקים ליד התמונה. anon: בלי כניסה. מסכי הכניסה ועמודי הדוגמה בלבד,
// כך שאין בהם אדם אמיתי. ברקוד פתוח של שובר לא מצלמים: הקוד של שובר הדוגמה בפורמט
// של שובר אמיתי, וברקוד סריק לא שמים בדף חנות ציבורי
export const SHOTS = [
  { name: '1-start', path: '/start', anon: true, wait: 2800, title: 'ATB באולינג בטלפון', sub: 'אפליקציה אחת ללקוחות ולצוות', alt: 'מסך הפתיחה: בחירה בין הכניסה ללקוחות לכניסה לצוות' },
  { name: '2-vouchers', path: '/v?demo=1', title: 'השוברים שלך בכיס', sub: 'מציגים את הברקוד בקבלה ומשחקים', alt: 'האזור האישי של לקוח: השוברים, כמה משחקים נשארו ועד מתי הם בתוקף' },
  { name: '3-event', path: '/e/demo', title: 'כל פרטי האירוע שלך', sub: 'שעות, לוח זמנים ומה כלול', alt: 'דף האירוע של לקוח: התאריך, השעות, לוח הזמנים ומה כלול' },
  { name: '4-quote', path: '/quote/demo', title: 'הצעת מחיר בטלפון', sub: 'קוראים, חותמים ומשריינים תאריך', alt: 'הצעת מחיר לאירוע: הפרטים, המחיר והחתימה מהטלפון' },
  { name: '5-customer-login', path: '/v/login', anon: true, title: 'נכנסים בלי סיסמה', sub: 'מספר טלפון וקוד חד פעמי בוואטסאפ', alt: 'הכניסה ללקוחות: מספר טלפון וקוד חד פעמי שנשלח בוואטסאפ' },
  { name: '6-staff-login', path: '/login', anon: true, title: 'גם הצוות נכנס מכאן', sub: 'משמרות, משימות וסריקת שוברים', alt: 'הכניסה לצוות של ATB: טלפון או אימייל וסיסמה' },
]

// App content › Sign-in details. גוגל דורשת אנגלית ופרטים שעובדים תמיד. שם המשתמש
// הוא מספר ההדגמה; הסיסמה היא הקוד מהכרטיס "גישה לבודקי החנויות" (הגדרות › מערכת
// › כתובת), ובעל החשבון מעתיק אותה בעצמו. הקוד לא נכתב כאן ולא בשום קובץ
export const SIGN_IN = [
  {
    name: 'Customer area',
    notes: `The interface is in Hebrew (right to left). On the first screen tap the lime tile on the right ("לקוחות"). Enter the phone number ${DEMO_PHONE} and continue, then type the password as the 6-digit one-time code. Real customers receive this code by WhatsApp; the demo number needs no message, and the same code works every time. The demo account shows sample vouchers: tap "הצגת ברקוד" to show the QR code that the front desk scans. Sign out with the "יציאה" button at the top.`,
  },
  {
    name: 'Staff area',
    notes: `On the first screen tap the purple tile on the left ("צוות"). Enter the phone number ${DEMO_PHONE} and the password. The demo staff account has a minimal role with no access to customer or business data, so it shows the personal screens only: home, my tasks, my clock-in badge and profile. Sign out with the sign-out icon in the menu at the top ("התנתקות"). Accounts are not created in the app: staff accounts are opened by the management of the venue, and a customer area exists once the venue issues vouchers to a phone number. Vouchers are redeemed in person at the venue; nothing is sold inside the app.`,
  },
]

const LIMITS = [
  ['שם האפליקציה', NAME, 30],
  ['תיאור קצר', SHORT, 80],
  ['תיאור מלא', FULL, 4000],
  ['טקסט חלופי · גרפיקת הכותרת', FEATURE_ALT, 140],
  ...SHOTS.flatMap((s) => [[`טקסט חלופי · ${s.name}`, s.alt, 140]]),
]

/** האורך כמו שגוגל סופרת: תווים, לא בתים. נעצר על חריגה ועל מקף ארוך */
export function check() {
  const all = [...LIMITS.map((l) => l[1]), ...SHOTS.flatMap((s) => [s.title, s.sub]), ...SIGN_IN.map((s) => s.notes)]
  const longDash = new RegExp('[' + String.fromCharCode(0x2013, 0x2014) + ']')
  for (const t of all) if (longDash.test(t)) throw new Error('מקף ארוך: ' + t.slice(0, 40))
  return LIMITS.map(([label, text, max]) => {
    const len = [...text].length
    if (len > max) throw new Error(`${label}: ${len} תווים, המגבלה ${max}`)
    return { label, len, max }
  })
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  const rows = check()
  const len = Object.fromEntries(rows.map((r) => [r.label, `${r.len} מתוך ${r.max}`]))
  const block = (t) => '```\n' + t + '\n```'
  const md = [
    '# הטקסטים ל-Google Play',
    '',
    'נוצר מ-`he.mjs`. לא עורכים כאן: משנים שם ומריצים `node store/google-play/he.mjs`.',
    'האורכים נספרו בקוד, בתווים.',
    '',
    '## דף החנות (Main store listing), שפת ברירת מחדל: עברית',
    '',
    `### שם האפליקציה (App name) · ${len['שם האפליקציה']}`,
    block(NAME),
    `### תיאור קצר (Short description) · ${len['תיאור קצר']}`,
    block(SHORT),
    `### תיאור מלא (Full description) · ${len['תיאור מלא']}`,
    block(FULL),
    '## טקסט חלופי לתמונות (Alt text), עד 140 לכל תמונה',
    '',
    `### גרפיקת הכותרת · feature-1024x500.png · ${len['טקסט חלופי · גרפיקת הכותרת']}`,
    block(FEATURE_ALT),
    ...SHOTS.flatMap((s) => [`### phone-${s.name}.png · ${len[`טקסט חלופי · ${s.name}`]}`, block(s.alt)]),
    '## כתובות',
    '',
    `- מדיניות פרטיות (Privacy policy): ${LISTING.privacyPolicyUrl}`,
    `- אתר (Website): ${LISTING.marketingUrl}`,
    '',
    '## הוראות כניסה לבודק (App content › Sign-in details), באנגלית',
    '',
    `שם המשתמש בשתי הכניסות: \`${DEMO_PHONE}\`. הסיסמה: הקוד מהכרטיס "גישה לבודקי החנויות"`,
    'במערכת (הגדרות › מערכת › כתובת). מעתיקים אותו משם ישר לשדה הסיסמה, לא לקובץ.',
    '',
    ...SIGN_IN.flatMap((s) => [`### ${s.name} · ${[...s.notes].length} תווים`, block(s.notes)]),
    '',
  ].join('\n')
  writeFileSync(new URL('./texts.md', import.meta.url), md)
  for (const r of rows) console.log(String(r.len).padStart(5), '/', String(r.max).padEnd(5), r.label)
  console.log('texts.md נכתב')
}
