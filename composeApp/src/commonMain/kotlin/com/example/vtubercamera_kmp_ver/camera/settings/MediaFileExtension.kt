package com.example.vtubercamera_kmp_ver.camera.settings

private const val MAX_EXTENSION_LENGTH = 5

/**
 * 元のファイル名から、アプリ専用領域に保存するファイル名へ付ける拡張子を取り出す。
 *
 * 元のファイル名には日本語など ASCII 以外の文字が入りうる。`Char.isLetterOrDigit()` はそうした文字も通すため、
 * 拡張子に使える文字は ASCII の英数字だけに絞る。拡張子が無い、または ASCII の英数字が 1 文字も残らないときは
 * [fallback] を返す。保存先のファイル名はこの拡張子と時刻だけで組み立てるので、元の名前は保存名に影響しない。
 */
internal fun safeMediaExtension(originalName: String, fallback: String): String =
    originalName
        .substringAfterLast('.', missingDelimiterValue = "")
        .lowercase()
        .filter { it in 'a'..'z' || it in '0'..'9' }
        .take(MAX_EXTENSION_LENGTH)
        .ifEmpty { fallback }
