package com.example.newsly.data.reader

import org.json.JSONArray
import org.json.JSONObject

/** Turns a [StoryText] into JSON for saving on the device, and back. */
object StoryCodec {
    fun encode(story: StoryText): String {
        val blocks = JSONArray()
        story.blocks.forEach { b ->
            blocks.put(
                when (b) {
                    is StoryBlock.Paragraph -> JSONObject().put("p", b.text)
                    is StoryBlock.Heading -> JSONObject().put("h", b.text)
                    is StoryBlock.Quote -> JSONObject().put("q", b.text)
                    is StoryBlock.ListItem -> JSONObject().put("li", b.text)
                    is StoryBlock.Image -> JSONObject().put("img", b.url).putOpt("caption", b.caption)
                },
            )
        }
        return JSONObject().put("blocks", blocks).putOpt("image", story.leadImage).putOpt("byline", story.byline).toString()
    }

    fun decode(text: String): StoryText? = runCatching {
        val json = JSONObject(text)
        val list = json.getJSONArray("blocks")
        val blocks = (0 until list.length()).mapNotNull { i ->
            val o = list.getJSONObject(i)
            when {
                o.has("p") -> StoryBlock.Paragraph(o.getString("p"))
                o.has("h") -> StoryBlock.Heading(o.getString("h"))
                o.has("q") -> StoryBlock.Quote(o.getString("q"))
                o.has("li") -> StoryBlock.ListItem(o.getString("li"))
                o.has("img") -> StoryBlock.Image(o.getString("img"), o.textOrNull("caption"))
                else -> null
            }
        }
        StoryText(blocks, json.textOrNull("image"), json.textOrNull("byline")).takeIf { blocks.isNotEmpty() }
    }.getOrNull()

    private fun JSONObject.textOrNull(key: String): String? = if (has(key) && !isNull(key)) getString(key) else null
}
