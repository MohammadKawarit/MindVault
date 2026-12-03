package com.mindvault.ai.tokenization.sentencepiece

import ai.djl.sentencepiece.SpTokenizer
import java.io.InputStream

class SentencePieceTokenizer(modelStream: InputStream) {

    private val tokenizer: SpTokenizer = SpTokenizer(modelStream)

    /**
     * Encodes a text into SentencePiece tokens.
     * Returns a list of String tokens.
     */
    fun encode(text: String): List<String> {
        return tokenizer.tokenize(text)
    }

    /**
     * Encodes a text into SentencePiece token IDs.
     * Returns a list of Long token IDs.
     */
    fun encodeAsIds(text: String): List<Long> {
        return tokenizer.processor.encode(text).map { it.toLong() }
    }

    /**
     * Decodes a list of token IDs back into a String.
     */
    fun decode(tokenIds: List<Long>): String {
        return tokenizer.processor.decode(tokenIds.map { it.toInt() }.toIntArray())
    }

    /**
     * Returns the ID of the End-of-Sequence token.
     * For Gemma, it's typically 1.
     */
    fun getEosTokenId(): Int = 1

    /**
     * Returns the ID of the Unknown token.
     */
    fun getUnkTokenId(): Int = 0

    fun getPadTokenId(): Int = 0
}
