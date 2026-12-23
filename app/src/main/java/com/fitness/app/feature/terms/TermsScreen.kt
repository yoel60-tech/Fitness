package com.fitness.app.feature.terms

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * Terms of use and privacy policy (Hebrew). Opened from Settings and from the sign-in screen,
 * where it has to be approved before signing in. Plain static text.
 */
private enum class Kind { PART, HEAD, PARA, BULLET }

private data class Block(val kind: Kind, val text: String)

private const val UPDATED = "עודכן: 23 בדצמבר 2026"

/** Shown in the policy, on the web pages and as the report address. */
const val CONTACT_EMAIL = "support.baktanaenglish@gmail.com"

private val BLOCKS = listOf(
    Block(Kind.PART, "תנאי שימוש"),
    Block(Kind.HEAD, "1. הסכמה לתנאים"),
    Block(Kind.PARA, "השימוש באפליקציית מעקב תזונה (Fitness) (להלן: \"האפליקציה\") כפוף לתנאי שימוש אלה ולמדיניות הפרטיות שבהמשך. אם אינך מסכימ/ה להם, אין להשתמש באפליקציה."),
    Block(Kind.PARA, "מעקב תזונה היא אפליקציה לרישום מה שאכלת בטקסט חופשי בעברית, וחישוב קלוריות וחלבון מול יעד יומי, עם שיתוף בין בני משפחה, מעקב אימונים, צילום צלחת להערכת קלוריות ואפליקציה לשעון Wear OS."),
    Block(Kind.HEAD, "2. האפליקציה ניתנת כמות שהיא"),
    Block(Kind.PARA, "האפליקציה ניתנת לשימוש \"כמות שהיא\" (AS IS) ו\"כפי שהיא זמינה\", ללא כל אחריות, מפורשת או משתמעת, לרבות אחריות לדיוק, לשלמות, להתאמה למטרה מסוימת או לפעולה ללא תקלות או שגיאות."),
    Block(Kind.HEAD, "3. אחריות המשתמש/ת לתוכן ולנתונים"),
    Block(Kind.PARA, "המשתמש/ת אחראי/ת באופן בלעדי לכל תוכן ונתון שהוא/היא מזין/ה, שומר/ת או משתף/ת באפליקציה, ולכך שיש לו/ה הזכות להשתמש בהם."),
    Block(Kind.PARA, "הארוחות שאת/ה רושם/ת, הטקסט החופשי שאת/ה כותב/ת, המנות השמורות והיעדים שהגדרת הם באחריותך. חישובי הקלוריות והחלבון, מטקסט או מתמונה, נוצרים אוטומטית על ידי בינה מלאכותית, והם הערכה בלבד שעלולה להיות שגויה, ולכן יש לבדוק ולתקן אותם לפני שמירה. באחריותך לשתף את קוד ההזמנה למשפחה רק עם מי שאת/ה רוצה שיצטרף."),
    Block(Kind.PARA, "באחריות המשתמש/ת לשמור על סודיות פרטי הגישה שלו/ה ולגבות נתונים שחשובים לו/ה."),
    Block(Kind.HEAD, "4. הגבלת אחריות"),
    Block(Kind.PARA, "מפתח האפליקציה (להלן: \"המפתח\") לא יישא באחריות לכל נזק, ישיר או עקיף, כספי או אחר, לרבות אובדן נתונים, אובדן רווח או הפסד הנובע מהשימוש באפליקציה או מחוסר היכולת להשתמש בה, בכפוף לדין החל."),
    Block(Kind.PARA, "המידע התזונתי באפליקציה הוא כללי ואינו ייעוץ רפואי או תזונתי ואינו תחליף לו. מי שיש לו מצב רפואי או צורך תזונתי מיוחד מתבקש להיוועץ באיש מקצוע."),
    Block(Kind.PARA, "אין באמור כדי לפגוע בזכויות שאינן ניתנות להגבלה על פי דין."),
    Block(Kind.HEAD, "5. זמינות השירות"),
    Block(Kind.PARA, "המפתח אינו מתחייב לזמינות רציפה או ללא הפרעות של האפליקציה או של השירותים שמאחוריה, ולא לכך שהם יהיו נקיים מתקלות, מהפסקות או מאובדן נתונים."),
    Block(Kind.HEAD, "6. שינוי והפסקת השירות"),
    Block(Kind.PARA, "המפתח רשאי בכל עת, לפי שיקול דעתו, לשנות את האפליקציה או את התנאים שלה, להוסיף או להסיר יכולות, או להפסיק את השירות כולו או חלקו, עם הודעה מראש או בלעדיה."),
    Block(Kind.HEAD, "7. דין חל"),
    Block(Kind.PARA, "על תנאים אלה ועל השימוש באפליקציה יחול דין מדינת ישראל בלבד. הסמכות הבלעדית לדון בכל מחלוקת תהיה לבתי המשפט המוסמכים בישראל."),
    Block(Kind.PART, "מדיניות פרטיות"),
    Block(Kind.PARA, "מדיניות זו חלה על אפליקציית מעקב תזונה (Fitness) בטלפון ובשעון. ליצירת קשר: $CONTACT_EMAIL"),
    Block(Kind.HEAD, "מה נאסף"),
    Block(Kind.BULLET, "חשבון: ההתחברות היא עם חשבון Google דרך Firebase Authentication. נקלטים השם, כתובת האימייל ומזהה משתמש."),
    Block(Kind.BULLET, "פרופיל: שם התצוגה, השיוך למשפחה והיעדים היומיים. אם תבחר/י להזין אותם, גם משקל, גובה, שנת לידה ומין, לצורך הערכת שריפת הקלוריות במנוחה."),
    Block(Kind.BULLET, "מדידות גוף (לא חובה): משקל והיקפים שתזין/י."),
    Block(Kind.BULLET, "יומן האכילה: מועד האכילה, הטקסט שכתבת או הכתבת, פירוט הפריטים והערכת הערכים התזונתיים, מנות שמורות וימי פינוק."),
    Block(Kind.BULLET, "אימונים: אימונים, תרגילים ותכניות שתרשום/י, קישורי YouTube שתצרף/י, וקלוריות ומשך אימון שהתקבלו מאפליקציה אחרת באישורך."),
    Block(Kind.BULLET, "תמונות: תמונת צלחת שתצלם/י או תבחר/י נשלחת לצורך הערכת הקלוריות בלבד, ואינה נשמרת בשרתי האפליקציה."),
    Block(Kind.BULLET, "שימוש בשירות: מונה יומי של פניות לבינה המלאכותית, לצורך מניעת שימוש לרעה."),
    Block(Kind.BULLET, "האפליקציה אינה כוללת פרסומות או כלי ניתוח שימוש, ואינה אוספת מיקום או אנשי קשר."),
    Block(Kind.HEAD, "נתונים מ-Health Connect"),
    Block(Kind.PARA, "רק אם תאשר/י, האפליקציה קוראת מ-Health Connect את מספר הצעדים, הקלוריות הפעילות, סך הקלוריות שנשרפו וקצב חילוף החומרים הבסיסי. הנתונים משמשים רק להצגה במסך היום בטלפון. הם אינם נשלחים לשרת, אינם משותפים עם איש, אינם משמשים לפרסום ואינם נכתבים בחזרה. אפשר לבטל את ההרשאה בכל עת בהגדרות Health Connect."),
    Block(Kind.HEAD, "איפה הנתונים נשמרים ומי רואה אותם"),
    Block(Kind.BULLET, "בשרת: בשירותי Google Firebase (Authentication, Cloud Firestore ו-Cloud Functions), בהעברה מוצפנת. מי שאינו במשפחה שלך לא רואה את הנתונים."),
    Block(Kind.BULLET, "בני משפחה שהזמנת או שהצטרפת אליהם רואים את הפרופיל שלך (כולל משקל, גובה, שנת לידה ומין אם הוזנו), את יומן האכילה, היעדים, האימונים ורשימת המנות המשותפת. רק את/ה יכול/ה לשנות את היומן שלך. מדידות הגוף השבועיות וימי הפינוק גלויים רק לך."),
    Block(Kind.BULLET, "בינה מלאכותית: הטקסט שכתבת על מה שאכלת (עם עד שש ההודעות הקודמות באותה שיחה), שם מזון לצורך המרת יחידות, ותמונות צלחת, נשלחים דרך פונקציית שרת אל ה-API של Claude של חברת Anthropic. אין לצלם או לכתוב פרטים אישיים שאינם קשורים לארוחה."),
    Block(Kind.BULLET, "קישור YouTube שצירפת נשלח לשירות YouTube של Google כדי לקבל את שם הסרטון ואורכו. סריקת ברקוד נעשית בסורק של Google Play services."),
    Block(Kind.BULLET, "בטלפון ובשעון: עותק של הנתונים נשמר במכשיר לעבודה ללא חיבור, וסיכום היום נשלח לשעון המחובר."),
    Block(Kind.BULLET, "ייצוא לאקסל: הקובץ נוצר בשרת לפי בקשתך, נשמר זמנית בטלפון ונשלח רק לאפליקציה שתבחר/י."),
    Block(Kind.BULLET, "המידע שלך לא נמכר ולא מועבר לגורמים אחרים, מלבד נותני השירות שצוינו לצורך הפעלת האפליקציה, או אם נידרש לכך על פי דין."),
    Block(Kind.HEAD, "ילדים"),
    Block(Kind.PARA, "האפליקציה אינה מיועדת לילדים מתחת לגיל 13."),
    Block(Kind.HEAD, "שמירה ומחיקה"),
    Block(Kind.PARA, "הנתונים נשמרים כל עוד החשבון קיים. אפשר למחוק ארוחות ומנות שמורות מתוך האפליקציה. מחיקת החשבון וכל הנתונים: בהגדרות, \"מחיקת חשבון\", או בדף מחיקת החשבון באתר, או בפנייה אל $CONTACT_EMAIL."),
    Block(Kind.PARA, "במחיקת חשבון נמחקים ההתחברות, הפרופיל, היומן, המדידות, האימונים וימי הפינוק. אם נשארים בני משפחה אחרים, המנות ברשימה המשותפת נשארות להם, בלי המזהה שלך. אם היית לבד במשפחה, גם היא נמחקת."),
    Block(Kind.HEAD, "שינויים במדיניות"),
    Block(Kind.PARA, "ייתכנו עדכונים במסמך זה. הגרסה העדכנית תופיע באפליקציה ובאתר, עם תאריך העדכון."),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TermsScreen(onBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("תנאי שימוש ומדיניות פרטיות") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowForward, contentDescription = "חזור")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Text(
                text = UPDATED,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            BLOCKS.forEach { block ->
                when (block.kind) {
                    Kind.PART -> Text(
                        text = block.text,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 24.dp),
                    )
                    Kind.HEAD -> Text(
                        text = block.text,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 16.dp),
                    )
                    Kind.PARA -> Text(
                        text = block.text,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                    Kind.BULLET -> Row(modifier = Modifier.padding(top = 6.dp)) {
                        Text(text = "• ", style = MaterialTheme.typography.bodyMedium)
                        Text(text = block.text, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            Text(text = "", modifier = Modifier.padding(bottom = 24.dp))
        }
    }
}
