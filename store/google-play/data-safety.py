# הטופס Data safety של Google Play כקובץ לייבוא (App content > Data safety > Import
# from CSV). ממלא את התשובות שב-forms.md לתוך קובץ הדוגמה הרשמי של גוגל, כך שהמבנה
# נשאר שלה. קובץ הדוגמה: הקישור "download a sample CSV" בדף העזרה
# support.google.com/googleplay/android-developer/answer/10787469
# הרצה: python store/google-play/data-safety.py <קובץ הדוגמה שהורד>
# לא נוסה מול ייבוא אמיתי: אחרי הייבוא עוברים על מסך הסיכום מול forms.md.
import csv
import io
import os
import sys

APP, ACCOUNT, ANALYTICS, SECURITY = 'PSL_APP_FUNCTIONALITY', 'PSL_ACCOUNT_MANAGEMENT', 'PSL_ANALYTICS', 'PSL_FRAUD_PREVENTION_SECURITY'
# סוג מידע: (הקבוצה שלו בטופס, חובה או רשות, למה נאסף). הכול נאסף בלבד, לא משותף
TYPES = {
    'PSL_NAME': ('PSL_DATA_TYPES_PERSONAL', 'REQUIRED', [APP, ACCOUNT]),
    'PSL_EMAIL': ('PSL_DATA_TYPES_PERSONAL', 'OPTIONAL', [APP, ACCOUNT]),
    'PSL_USER_ACCOUNT': ('PSL_DATA_TYPES_PERSONAL', 'REQUIRED', [APP, ACCOUNT]),
    'PSL_PHONE': ('PSL_DATA_TYPES_PERSONAL', 'REQUIRED', [APP, ACCOUNT]),
    'PSL_OTHER_PERSONAL': ('PSL_DATA_TYPES_PERSONAL', 'OPTIONAL', [APP, SECURITY]),
    'PSL_PURCHASE_HISTORY': ('PSL_DATA_TYPES_FINANCIAL', 'REQUIRED', [APP]),
    'PSL_PHOTOS': ('PSL_DATA_TYPES_PHOTOS_AND_VIDEOS', 'OPTIONAL', [APP]),
    'PSL_USER_GENERATED_CONTENT': ('PSL_DATA_TYPES_APP_ACTIVITY', 'OPTIONAL', [APP]),
    'PSL_CRASH_LOGS': ('PSL_DATA_TYPES_APP_PERFORMANCE', 'REQUIRED', [ANALYTICS]),
    'PSL_PERFORMANCE_DIAGNOSTICS': ('PSL_DATA_TYPES_APP_PERFORMANCE', 'REQUIRED', [ANALYTICS]),
    'PSL_DEVICE_ID': ('PSL_DATA_TYPES_IDENTIFIERS', 'OPTIONAL', [APP]),
}

answers = {
    ('PSL_DATA_COLLECTION_COLLECTS_PERSONAL_DATA', ''): 'TRUE',
    ('PSL_DATA_COLLECTION_ENCRYPTED_IN_TRANSIT', ''): 'TRUE',
    ('PSL_DATA_COLLECTION_USER_REQUEST_DELETE', ''): 'TRUE',
}
for t, (group, control, purposes) in TYPES.items():
    use = 'PSL_DATA_USAGE_RESPONSES:' + t + ':'
    answers[(group, t)] = 'TRUE'
    answers[(use + 'PSL_DATA_USAGE_COLLECTION_AND_SHARING', 'PSL_DATA_USAGE_ONLY_COLLECTED')] = 'TRUE'
    answers[(use + 'PSL_DATA_USAGE_EPHEMERAL', '')] = 'FALSE'
    answers[(use + 'DATA_USAGE_USER_CONTROL', 'PSL_DATA_USAGE_USER_CONTROL_' + control)] = 'TRUE'
    for p in purposes:
        answers[(use + 'DATA_USAGE_COLLECTION_PURPOSE', p)] = 'TRUE'

raw = open(sys.argv[1], 'rb').read()
bom = raw.startswith(b'\xef\xbb\xbf')
rows = list(csv.reader(io.StringIO(raw.decode('utf-8-sig'), newline='')))
left = dict(answers)
for r in rows[1:]:
    r[2] = left.pop((r[0], r[1]), '')
# תשובה שלא מצאה את השורה שלה = גוגל שינתה מזהה. עוצרים במקום לייבא טופס חלקי
assert not left, 'אין שורה בקובץ הדוגמה: %s' % sorted(left)

out = os.path.join(os.path.dirname(os.path.abspath(__file__)), 'data-safety.csv')
with open(out, 'w', encoding='utf-8-sig' if bom else 'utf-8', newline='') as f:
    csv.writer(f, lineterminator='\r\n' if b'\r\n' in raw else '\n').writerows(rows)
print(len(rows) - 1, 'rows,', len(answers), 'answered:', sum(v == 'TRUE' for v in answers.values()), 'TRUE,', sum(v == 'FALSE' for v in answers.values()), 'FALSE')
