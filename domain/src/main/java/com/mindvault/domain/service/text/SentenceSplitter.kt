package com.mindvault.domain.service.text

import java.text.BreakIterator
import java.util.Locale

class SentenceSplitter {
    fun split(text: String): List<String> {
        if (text.isBlank()) return emptyList()

        val iterator = BreakIterator.getSentenceInstance(Locale.US)
        iterator.setText(text)

        val sentences = mutableListOf<String>()
        var start = iterator.first()
        var end = iterator.next()

        while (end != BreakIterator.DONE) {
            val sentence = text.substring(start, end).trim()
            if (sentence.isNotEmpty()) {
                sentences.add(sentence)
            }
            start = end
            end = iterator.next()
        }
        return sentences
    }

    /**
     * Splits text into sentences and then groups them into chunks of a reasonable size.
     */
    fun chunk(text: String, maxChunkSize: Int = 256): List<String> {
        val sentences = split(text)
        if (sentences.isEmpty()) return emptyList()

        val chunks = mutableListOf<String>()
        var currentChunk = StringBuilder()

        for (sentence in sentences) {
            // If adding the next sentence exceeds the max size, save the current chunk and start a new one.
            if (currentChunk.length + sentence.length > maxChunkSize) {
                if (currentChunk.isNotEmpty()) {
                    chunks.add(currentChunk.toString().trim())
                }
                currentChunk = StringBuilder(sentence)
            } else {
                if (currentChunk.isNotEmpty()) {
                    currentChunk.append(" ")
                }
                currentChunk.append(sentence)
            }
        }

        // Add the last chunk
        if (currentChunk.isNotEmpty()) {
            chunks.add(currentChunk.toString().trim())
        }

        return chunks
    }
}
