package com.rudnam.morning.model

import java.time.LocalDate
import java.util.Locale

/**
 * Every word the app shows, in English and Japanese. The phone's language (or the
 * language picked for the app in Android's settings) chooses; anything else is English.
 * Kept in code rather than string resources because model code and notifications build
 * sentences from them too, and the plain unit tests run without Android.
 */
interface Words {
    // Dates and times
    val weekdays: List<String>
    fun dayLabel(date: LocalDate): String
    /** A day in the log: "Tu 15", "15(火)". */
    fun logDay(date: LocalDate): String
    fun month(date: LocalDate, withYear: Boolean): String
    fun minutesLong(minutes: Long): String
    fun minutesShort(minutes: Long): String
    /** A length of time: "24 min", "1 h 5 min". */
    fun duration(minutes: Long): String

    // Tabs and shared
    val today: String
    val log: String
    val review: String
    val habits: String
    val settings: String
    val done: String
    val cancel: String
    val save: String
    val start: String
    val pause: String
    val resume: String
    val stop: String
    val holdToStop: String
    val later: String
    val set: String
    val undo: String
    val delete: String

    // Routine
    val routine: String
    val morning: String
    val day: String
    val evening: String
    val partOfDay: String
    val repeatDays: String
    val everyDay: String
    val missedYesterday: String
    fun routineDoneCount(done: Int, total: Int): String
    val routineDoneShowList: String
    val addItem: String
    val routineItem: String
    val newRoutineItem: String
    val name: String
    val remove: String
    val dragToReorder: String
    val widgetEmpty: String

    // Focus
    val focus: String
    val focusBreak: String
    val paused: String
    val onTheWeb: String
    fun pomodoro(n: Int): String
    fun pomodoroDone(n: Int): String
    val startFocus: String
    val startAnother: String
    val whatAreYouOn: String
    fun started(time: String): String
    fun ends(time: String): String
    fun until(time: String): String
    fun breakUntil(time: String): String
    fun pausedLeft(left: String): String
    fun nextPomodoroAt(n: Int, time: String): String
    fun pomodoroUntil(n: Int, time: String): String
    fun focusSpan(from: String, to: String, finished: Int): String
    fun doneToday(n: Int): String
    fun lengths(focus: Int, brk: Int): String

    // Start sheet
    val focusOn: String
    val focusOnHint: String
    val recent: String
    val length: String
    val other: String
    fun startMinutes(minutes: Int): String

    // Log & Review
    val timeSpent: String
    val thisWeek: String
    val thisMonth: String
    val allTime: String
    fun activeDaysOf(n: Int, of: Int): String
    val noHabitsYet: String
    val noLabel: String
    val noPomodorosYet: String
    val editDetails: String
    val pomodoros: String
    val journal: String
    val journalPrompt: String
    val write: String
    val edit: String
    val close: String
    val mood: String
    /** From awful to great. */
    val moods: List<String>
    val firstTomorrow: String
    val logEmpty: String

    // Settings
    val pomodoroSetting: String
    val focusOnExample: String
    val focusMinutes: String
    val breakMinutes: String
    val sync: String
    val signedIn: String
    val signOut: String
    val useOnWeb: String
    val signIn: String

    // Update
    fun updateReady(version: String): String
    val updateBody: String
    val update: String

    // Weather
    val weather: String
    val goodForWalk: String
    val stayIndoors: String
    fun weatherCondition(condition: WeatherCondition): String
    fun indoorsReason(reason: IndoorsReason): String
    val weatherPermissionHint: String
    val allowLocation: String

    // Problems
    val notificationsOff: String
    val notificationsOffBody: String
    val openSettings: String

    // Notification channels
    val channelFocus: String
    val channelStart: String
    val channelEnd: String
    val channelSync: String

    companion object {
        /** The words for the language the app runs in now. */
        val now: Words get() = if (Locale.getDefault().language == "ja") Ja else En
    }
}

object En : Words {
    override val weekdays = listOf("Su", "Mo", "Tu", "We", "Th", "Fr", "Sa")
    private val months = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    private val monthsLong = listOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December")
    override fun dayLabel(date: LocalDate) = "${weekdays[date.dayOfWeek.value % 7]} ${date.dayOfMonth} ${months[date.monthValue - 1]}"
    override fun logDay(date: LocalDate) = "${weekdays[date.dayOfWeek.value % 7]} ${date.dayOfMonth}"
    override fun month(date: LocalDate, withYear: Boolean) = monthsLong[date.monthValue - 1] + if (withYear) " ${date.year}" else ""
    override fun minutesLong(minutes: Long) = if (minutes < 60) "$minutes min" else "${minutes / 60} h %02d".format(minutes % 60)
    override fun minutesShort(minutes: Long) = "$minutes min"
    override fun duration(minutes: Long) = if (minutes < 60) "$minutes min" else "${minutes / 60} h ${minutes % 60} min"

    override val today = "Today"
    override val log = "Log"
    override val review = "Review"
    override val habits = "Habits"
    override val settings = "Settings"
    override val done = "Done"
    override val cancel = "Cancel"
    override val save = "Save"
    override val start = "Start"
    override val pause = "Pause"
    override val resume = "Resume"
    override val stop = "Stop"
    override val holdToStop = "Hold to stop"
    override val later = "Later"
    override val set = "Set"
    override val undo = "Undo"
    override val delete = "Delete"

    override val routine = "Routine"
    override val morning = "Morning"
    override val day = "Day"
    override val evening = "Evening"
    override val partOfDay = "Time of day"
    override val repeatDays = "Days"
    override val everyDay = "Every day"
    override val missedYesterday = "Missed yesterday"
    override fun routineDoneCount(done: Int, total: Int) = "$done/$total routine"
    override val routineDoneShowList = "Routine, all done. Show the list"
    override val addItem = "Add item"
    override val routineItem = "Routine item"
    override val newRoutineItem = "New routine item"
    override val name = "Name"
    override val remove = "Remove"
    override val dragToReorder = "Drag to reorder"
    override val widgetEmpty = "Add your routine in Intent's settings."

    override val focus = "Focus"
    override val focusBreak = "Break"
    override val paused = "Paused"
    override val onTheWeb = "On the web"
    override fun pomodoro(n: Int) = "Pomodoro $n"
    override fun pomodoroDone(n: Int) = "Pomodoro $n done"
    override val startFocus = "Start focus"
    override val startAnother = "Start another"
    override val whatAreYouOn = "What are you working on?"
    override fun started(time: String) = "Started $time"
    override fun ends(time: String) = "Ends $time"
    override fun until(time: String) = "Until $time"
    override fun breakUntil(time: String) = "Break until $time"
    override fun pausedLeft(left: String) = "Paused · $left left"
    override fun nextPomodoroAt(n: Int, time: String) = "Pomodoro $n at $time"
    override fun pomodoroUntil(n: Int, time: String) = "Pomodoro $n · until $time"
    override fun focusSpan(from: String, to: String, finished: Int) = "Focus $from–$to · $finished"
    override fun doneToday(n: Int) = "$n done today"
    override fun lengths(focus: Int, brk: Int) = "$focus min · $brk min break"

    override val focusOn = "Focus on"
    override val focusOnHint = "What you're working on"
    override val recent = "Recent"
    override val length = "Length"
    override val other = "Other"
    override fun startMinutes(minutes: Int) = "Start $minutes min"

    override val timeSpent = "Time spent"
    override val thisWeek = "This week"
    override val thisMonth = "This month"
    override val allTime = "All time"
    override fun activeDaysOf(n: Int, of: Int) = "$n of $of days"
    override val noHabitsYet = "No habits yet."
    override val noLabel = "No label"
    override val noPomodorosYet = "No pomodoros yet."
    override val editDetails = "Edit details"
    override val pomodoros = "Pomodoros"
    override val journal = "Journal"
    override val journalPrompt = "A few lines on how today went…"
    override val write = "Write"
    override val edit = "Edit"
    override val close = "Close"
    override val mood = "Mood"
    override val moods = listOf("Awful", "Bad", "Okay", "Good", "Great")
    override val firstTomorrow = "First tomorrow"
    override val logEmpty = "Each morning gets one row here, starting with your first pomodoro or tick."

    override val pomodoroSetting = "Pomodoro"
    override val focusOnExample = "e.g. Full Stack Open"
    override val focusMinutes = "Focus, minutes"
    override val breakMinutes = "Break, minutes"
    override val sync = "Sync"
    override val signedIn = "Signed in with Google"
    override val signOut = "Sign out"
    override val useOnWeb = "Use Intent on the web too"
    override val signIn = "Sign in"

    override fun updateReady(version: String) = "Intent $version is ready"
    override val updateBody = "Play installs it and opens Intent again."
    override val update = "Update"

    override val weather = "Weather"
    override val goodForWalk = "Good for a walk"
    override val stayIndoors = "Better to stay indoors"
    override fun weatherCondition(condition: WeatherCondition) = when (condition) {
        WeatherCondition.Clear -> "Clear"
        WeatherCondition.PartlyCloudy -> "Partly cloudy"
        WeatherCondition.Cloudy -> "Cloudy"
        WeatherCondition.Fog -> "Fog"
        WeatherCondition.Drizzle -> "Drizzle"
        WeatherCondition.Rain -> "Rain"
        WeatherCondition.FreezingRain -> "Freezing rain"
        WeatherCondition.Snow -> "Snow"
        WeatherCondition.Showers -> "Showers"
        WeatherCondition.Thunderstorm -> "Thunderstorm"
    }
    override fun indoorsReason(reason: IndoorsReason) = when (reason) {
        IndoorsReason.Precipitation -> "Wet outside"
        IndoorsReason.RainSoon -> "Rain expected soon"
        IndoorsReason.Wind -> "Strong wind"
        IndoorsReason.Cold -> "Freezing"
        IndoorsReason.Hot -> "Too hot"
    }
    override val weatherPermissionHint = "Allow location to see morning weather and whether it's good for a walk."
    override val allowLocation = "Allow location"

    override val notificationsOff = "Notifications are off"
    override val notificationsOffBody = "The focus timer needs notifications to show."
    override val openSettings = "Open settings"

    override val channelFocus = "Focus timer"
    override val channelStart = "Pomodoro starts"
    override val channelEnd = "Pomodoro ends"
    override val channelSync = "Sync"
}

object Ja : Words {
    override val weekdays = listOf("日", "月", "火", "水", "木", "金", "土")
    override fun dayLabel(date: LocalDate) = "${date.monthValue}月${date.dayOfMonth}日(${weekdays[date.dayOfWeek.value % 7]})"
    override fun logDay(date: LocalDate) = "${date.dayOfMonth}(${weekdays[date.dayOfWeek.value % 7]})"
    override fun month(date: LocalDate, withYear: Boolean) = (if (withYear) "${date.year}年" else "") + "${date.monthValue}月"
    override fun minutesLong(minutes: Long) = if (minutes < 60) "${minutes}分" else "${minutes / 60}時間%02d分".format(minutes % 60)
    override fun minutesShort(minutes: Long) = "${minutes}分"
    override fun duration(minutes: Long) = if (minutes < 60) "${minutes}分" else "${minutes / 60}時間${minutes % 60}分"

    override val today = "今日"
    override val log = "記録"
    override val review = "振り返り"
    override val habits = "習慣"
    override val settings = "設定"
    override val done = "完了"
    override val cancel = "キャンセル"
    override val save = "保存"
    override val start = "開始"
    override val pause = "一時停止"
    override val resume = "再開"
    override val stop = "停止"
    override val holdToStop = "長押しで停止"
    override val later = "あとで"
    override val set = "未設定"
    override val undo = "取り消す"
    override val delete = "削除"

    override val routine = "ルーティン"
    override val morning = "朝"
    override val day = "昼"
    override val evening = "夜"
    override val partOfDay = "時間帯"
    override val repeatDays = "曜日"
    override val everyDay = "毎日"
    override val missedYesterday = "昨日は未完了"
    override fun routineDoneCount(done: Int, total: Int) = "ルーティン $done/$total"
    override val routineDoneShowList = "ルーティン完了。一覧を表示"
    override val addItem = "項目を追加"
    override val routineItem = "ルーティンの項目"
    override val newRoutineItem = "新しい項目"
    override val name = "名前"
    override val remove = "削除"
    override val dragToReorder = "ドラッグで並べ替え"
    override val widgetEmpty = "Intentの設定でルーティンを追加してください。"

    override val focus = "集中"
    override val focusBreak = "休憩"
    override val paused = "一時停止中"
    override val onTheWeb = "Webで実行中"
    override fun pomodoro(n: Int) = "ポモドーロ $n"
    override fun pomodoroDone(n: Int) = "ポモドーロ $n 完了"
    override val startFocus = "集中を始める"
    override val startAnother = "もう一回"
    override val whatAreYouOn = "何に取り組みますか？"
    override fun started(time: String) = "$time 開始"
    override fun ends(time: String) = "$time 終了"
    override fun until(time: String) = "$time まで"
    override fun breakUntil(time: String) = "$time まで休憩"
    override fun pausedLeft(left: String) = "一時停止中 · 残り $left"
    override fun nextPomodoroAt(n: Int, time: String) = "ポモドーロ $n は $time から"
    override fun pomodoroUntil(n: Int, time: String) = "ポモドーロ $n · $time まで"
    override fun focusSpan(from: String, to: String, finished: Int) = "集中 $from–$to · $finished"
    override fun doneToday(n: Int) = "今日は $n 回完了"
    override fun lengths(focus: Int, brk: Int) = "${focus}分 · 休憩${brk}分"

    override val focusOn = "取り組むこと"
    override val focusOnHint = "取り組んでいること"
    override val recent = "最近"
    override val length = "長さ"
    override val other = "その他"
    override fun startMinutes(minutes: Int) = "${minutes}分で始める"

    override val timeSpent = "使った時間"
    override val thisWeek = "今週"
    override val thisMonth = "今月"
    override val allTime = "すべて"
    override fun activeDaysOf(n: Int, of: Int) = "${of}日中 ${n}日"
    override val noHabitsYet = "まだ習慣はありません。"
    override val noLabel = "ラベルなし"
    override val noPomodorosYet = "まだポモドーロはありません。"
    override val editDetails = "詳細を編集"
    override val pomodoros = "ポモドーロ"
    override val journal = "日記"
    override val journalPrompt = "今日を振り返ってひとこと…"
    override val write = "書く"
    override val edit = "編集"
    override val close = "閉じる"
    override val mood = "気分"
    override val moods = listOf("最悪", "悪い", "ふつう", "良い", "最高")
    override val firstTomorrow = "明日はまず"
    override val logEmpty = "最初のポモドーロかチェックから、朝ごとに一行ずつ記録されます。"

    override val pomodoroSetting = "ポモドーロ"
    override val focusOnExample = "例: Full Stack Open"
    override val focusMinutes = "集中（分）"
    override val breakMinutes = "休憩（分）"
    override val sync = "同期"
    override val signedIn = "Googleでログイン中"
    override val signOut = "ログアウト"
    override val useOnWeb = "WebでもIntentを使う"
    override val signIn = "ログイン"

    override fun updateReady(version: String) = "Intent $version の準備ができました"
    override val updateBody = "Playでインストールして、Intentを開き直します。"
    override val update = "アップデート"

    override val weather = "天気"
    override val goodForWalk = "散歩日和"
    override val stayIndoors = "室内がよさそう"
    override fun weatherCondition(condition: WeatherCondition) = when (condition) {
        WeatherCondition.Clear -> "晴れ"
        WeatherCondition.PartlyCloudy -> "晴れ時々くもり"
        WeatherCondition.Cloudy -> "くもり"
        WeatherCondition.Fog -> "霧"
        WeatherCondition.Drizzle -> "霧雨"
        WeatherCondition.Rain -> "雨"
        WeatherCondition.FreezingRain -> "凍雨"
        WeatherCondition.Snow -> "雪"
        WeatherCondition.Showers -> "にわか雨"
        WeatherCondition.Thunderstorm -> "雷雨"
    }
    override fun indoorsReason(reason: IndoorsReason) = when (reason) {
        IndoorsReason.Precipitation -> "雨や雪"
        IndoorsReason.RainSoon -> "もうすぐ雨"
        IndoorsReason.Wind -> "強風"
        IndoorsReason.Cold -> "氷点下"
        IndoorsReason.Hot -> "暑すぎ"
    }
    override val weatherPermissionHint = "位置情報を許可すると、朝の天気と散歩できるかを表示します。"
    override val allowLocation = "位置情報を許可"

    override val notificationsOff = "通知がオフです"
    override val notificationsOffBody = "集中タイマーの表示には通知が必要です。"
    override val openSettings = "設定を開く"

    override val channelFocus = "集中タイマー"
    override val channelStart = "ポモドーロ開始"
    override val channelEnd = "ポモドーロ終了"
    override val channelSync = "同期"
}

/** Shorthand for [Words.now]. */
val words: Words get() = Words.now
