// הגרסה הבאה אצל אפל, כטיוטה: המספר מ-capacitor.config.json (ATBVersion), "מה חדש"
// וההערות לבודק מ-he.mjs. בלי --go רק מראה מה יקרה ולא משנה כלום. ההגשה עצמה
// ב-submit.mjs, ורק אחרי אישור של בעל החשבון. הקוד של חשבון ההדגמה ופרטי הקשר
// עוברים מהגרסה הקודמת, ולא מודפסים.
// הרצה: node store/release.mjs [--go]
import { readFileSync } from 'node:fs'
import { ENV, asc } from '../scripts/asc.mjs'
import { REVIEW_NOTES, WHATS_NEW } from './he.mjs'

const go = process.argv.includes('--go')
const config = JSON.parse(readFileSync(new URL('../capacitor.config.json', import.meta.url), 'utf8'))
const version = config.ios.appendUserAgent.split('ATBVersion/')[1]

const app = (await asc('GET', `/v1/apps?filter[bundleId]=${ENV.BUNDLE_ID}`)).data[0]
let ver = (await asc('GET', `/v1/apps/${app.id}/appStoreVersions?limit=1`)).data[0]
console.log(`at apple: ${ver.attributes.versionString} ${ver.attributes.appStoreState} | next: ${version}`)
console.log(WHATS_NEW)
if (!go) process.exit(0)

if (ver.attributes.versionString !== version) {
  ver = (
    await asc('POST', '/v1/appStoreVersions', {
      type: 'appStoreVersions',
      attributes: { platform: 'IOS', versionString: version, releaseType: 'AFTER_APPROVAL' },
      relationships: { app: { data: { type: 'apps', id: app.id } } },
    })
  ).data
  console.log('opened', ver.attributes.versionString, ver.attributes.appStoreState)
}
const loc = (await asc('GET', `/v1/appStoreVersions/${ver.id}/appStoreVersionLocalizations`)).data[0]
await asc('PATCH', `/v1/appStoreVersionLocalizations/${loc.id}`, {
  type: 'appStoreVersionLocalizations',
  id: loc.id,
  attributes: { whatsNew: WHATS_NEW },
})
console.log('what is new: written')

// אפל מקבלת עדכון של ההערות רק יחד עם פרטי הקשר שכבר שמורים אצלה
const review = (await asc('GET', `/v1/appStoreVersions/${ver.id}/appStoreReviewDetail`)).data
const { contactFirstName, contactLastName, contactPhone, contactEmail } = review.attributes
await asc('PATCH', `/v1/appStoreReviewDetails/${review.id}`, {
  type: 'appStoreReviewDetails',
  id: review.id,
  attributes: { notes: REVIEW_NOTES, contactFirstName, contactLastName, contactPhone, contactEmail },
})
console.log('review notes: written')
