// App languages: English, Persian, Arabic, Chinese, Russian, German, Turkish.
package com.pira.veloce

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection

val Vazirmatn =
    FontFamily(
        Font(R.font.vazirmatn_regular, FontWeight.Normal),
        Font(R.font.vazirmatn_bold, FontWeight.Bold),
    )

data class Lang(val code: String, val label: String, val rtl: Boolean)

val Languages =
    listOf(
        Lang("en", "English", false),
        Lang("fa", "فارسی", true),
        Lang("ar", "العربية", true),
        Lang("zh", "中文", false),
        Lang("ru", "Русский", false),
        Lang("de", "Deutsch", false),
        Lang("tr", "Türkçe", false),
    )

fun langOf(code: String) = Languages.firstOrNull { it.code == code } ?: Languages[0]

fun directionOf(code: String) = if (langOf(code).rtl) LayoutDirection.Rtl else LayoutDirection.Ltr

val LocalLang = staticCompositionLocalOf { "en" }

// UI strings by English source text. Missing entries fall back to English.
private val Strings: Map<String, Map<String, String>> =
    mapOf(
        "fa" to
            mapOf(
                "Home" to "خانه",
                "Servers" to "سرورها",
                "Routing" to "روتینگ",
                "Settings" to "تنظیمات",
                "Connect" to "اتصال",
                "Disconnect" to "قطع اتصال",
                "Connected" to "متصل",
                "Disconnected" to "قطع",
                "Connecting" to "در حال اتصال",
                "Add servers" to "افزودن سرور",
                "Add subscription" to "افزودن سابسکریپشن",
                "Choose a server" to "یک سرور انتخاب کن",
                "App selection" to "انتخاب اپ‌ها",
                "All" to "همه",
                "Exclude" to "استثنا",
                "Only" to "فقط",
                "Save" to "ذخیره",
                "Cancel" to "لغو",
                "Clear" to "پاک کردن",
                "Back" to "بازگشت",
                "Language" to "زبان",
                "Appearance" to "ظاهر",
                "Check updates" to "بررسی آپدیت",
            ),
        "ar" to
            mapOf(
                "Home" to "الرئيسية",
                "Servers" to "الخوادم",
                "Routing" to "التوجيه",
                "Settings" to "الإعدادات",
                "Connect" to "اتصال",
                "Disconnect" to "قطع الاتصال",
                "Connected" to "متصل",
                "Disconnected" to "غير متصل",
                "Connecting" to "جارٍ الاتصال",
                "Add servers" to "إضافة خوادم",
                "Choose a server" to "اختر خادمًا",
                "App selection" to "اختيار التطبيقات",
                "All" to "الكل",
                "Exclude" to "استثناء",
                "Only" to "فقط",
                "Save" to "حفظ",
                "Cancel" to "إلغاء",
                "Clear" to "مسح",
                "Back" to "رجوع",
                "Language" to "اللغة",
                "Appearance" to "المظهر",
                "Check updates" to "التحقق من التحديثات",
            ),
        "zh" to
            mapOf(
                "Home" to "主页",
                "Servers" to "服务器",
                "Routing" to "路由",
                "Settings" to "设置",
                "Connect" to "连接",
                "Disconnect" to "断开",
                "Connected" to "已连接",
                "Disconnected" to "未连接",
                "Connecting" to "正在连接",
                "Add servers" to "添加服务器",
                "Choose a server" to "选择服务器",
                "App selection" to "应用选择",
                "All" to "全部",
                "Exclude" to "排除",
                "Only" to "仅限",
                "Save" to "保存",
                "Cancel" to "取消",
                "Clear" to "清除",
                "Back" to "返回",
                "Language" to "语言",
                "Appearance" to "外观",
                "Check updates" to "检查更新",
            ),
        "ru" to
            mapOf(
                "Home" to "Главная",
                "Servers" to "Серверы",
                "Routing" to "Маршрутизация",
                "Settings" to "Настройки",
                "Connect" to "Подключить",
                "Disconnect" to "Отключить",
                "Connected" to "Подключено",
                "Disconnected" to "Отключено",
                "Connecting" to "Подключение",
                "Add servers" to "Добавить серверы",
                "Choose a server" to "Выберите сервер",
                "App selection" to "Выбор приложений",
                "All" to "Все",
                "Exclude" to "Исключить",
                "Only" to "Только",
                "Save" to "Сохранить",
                "Cancel" to "Отмена",
                "Clear" to "Очистить",
                "Back" to "Назад",
                "Language" to "Язык",
                "Appearance" to "Внешний вид",
                "Check updates" to "Проверить обновления",
            ),
        "de" to
            mapOf(
                "Home" to "Start",
                "Servers" to "Server",
                "Routing" to "Routing",
                "Settings" to "Einstellungen",
                "Connect" to "Verbinden",
                "Disconnect" to "Trennen",
                "Connected" to "Verbunden",
                "Disconnected" to "Getrennt",
                "Connecting" to "Verbinde",
                "Add servers" to "Server hinzufügen",
                "Choose a server" to "Server wählen",
                "App selection" to "App-Auswahl",
                "All" to "Alle",
                "Exclude" to "Ausschließen",
                "Only" to "Nur",
                "Save" to "Speichern",
                "Cancel" to "Abbrechen",
                "Clear" to "Leeren",
                "Back" to "Zurück",
                "Language" to "Sprache",
                "Appearance" to "Aussehen",
                "Check updates" to "Updates prüfen",
            ),
        "tr" to
            mapOf(
                "Home" to "Ana sayfa",
                "Servers" to "Sunucular",
                "Routing" to "Yönlendirme",
                "Settings" to "Ayarlar",
                "Connect" to "Bağlan",
                "Disconnect" to "Bağlantıyı kes",
                "Connected" to "Bağlı",
                "Disconnected" to "Bağlı değil",
                "Connecting" to "Bağlanıyor",
                "Add servers" to "Sunucu ekle",
                "Choose a server" to "Sunucu seç",
                "App selection" to "Uygulama seçimi",
                "All" to "Tümü",
                "Exclude" to "Hariç tut",
                "Only" to "Yalnızca",
                "Save" to "Kaydet",
                "Cancel" to "İptal",
                "Clear" to "Temizle",
                "Back" to "Geri",
                "Language" to "Dil",
                "Appearance" to "Görünüm",
                "Check updates" to "Güncellemeleri denetle",
            ),
    )

fun tr(lang: String, text: String): String = Strings[lang]?.get(text) ?: text
