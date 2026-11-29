package com.example.data.local

import org.json.JSONArray
import org.json.JSONObject

/**
 * 내부 숨김 보관용 Base JSON 기본 틀(Skeleton).
 * 외부 노출이나 연동 없이 파일 구조의 최소 틀만 비공개로 유지합니다.
 */
@Suppress("unused")
private object AlarmBaseJsonProtocol {

    private const val HIDDEN_FILE_NAME = ".base.json"
    private const val DOCUMENT_VERSION = 1

    private fun createEmptyFrameJson(): String {
        return JSONObject().apply {
            put("version", DOCUMENT_VERSION)
            put("items", JSONArray())
        }.toString()
    }
}
