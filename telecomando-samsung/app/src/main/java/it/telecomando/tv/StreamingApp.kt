package it.telecomando.tv

/** Store ids by TV year, newest first. */
enum class StreamingApp(val label: String, val ids: List<String>) {
    NETFLIX("Netflix", listOf("3201907018807", "11101200001")),
    YOUTUBE("YouTube", listOf("111299001912")),
    PRIME("Prime Video", listOf("3201910019365", "3201512006785")),
}
