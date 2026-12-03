package com.mindvault.ai.tokenization.wordpiece

import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.util.regex.Pattern

/**
 * A basic WordPiece tokenizer implementation inspired by Hugging Face's tflite-android-transformers.
 * This tokenizer handles splitting text into words and then further into word pieces based on a vocabulary.
 * It's suitable for models like BERT/CLIP text encoder.
 */
class WordpieceTokenizer(vocabStream: InputStream) {

    private val vocab: Map<String, Int>
    internal val clsToken: String = "[CLS]"
    internal val sepToken: String = "[SEP]"
    internal val unkToken: String = "[UNK]"
    internal val padToken: String = "[PAD]"

    private val maxInputCharsPerWord = 100
    private val whitespaceTokenizer: Pattern = Pattern.compile("\\s+")
    private val basicTokenizer: Pattern = Pattern.compile("([^a-zA-Z0-9가-힣])")

    init {
        vocab = loadVocab(vocabStream)
    }

    private fun loadVocab(vocabStream: InputStream): Map<String, Int> {
        val vocabMap = mutableMapOf<String, Int>()
        BufferedReader(InputStreamReader(vocabStream)).use { reader ->
            reader.lineSequence().forEachIndexed { index, line ->
                vocabMap[line.trim()] = index
            }
        }
        return vocabMap
    }

    /**
     * Tokenizes a text into WordPieces.
     */
    fun tokenize(text: String): List<String> {
        val tokens = mutableListOf<String>()
        tokens.add(clsToken)

        for (token in basicTokenize(text)) {
            val subTokens = wordpieceTokenize(token)
            tokens.addAll(subTokens)
        }

        tokens.add(sepToken)
        return tokens
    }

    /**
     * Converts a list of WordPiece tokens to their corresponding IDs.
     */
    fun convertTokensToIds(tokens: List<String>): List<Long> {
        return tokens.map { vocab[it]?.toLong() ?: vocab[unkToken]?.toLong() ?: 0L }
    }

    fun getPadTokenId(): Int {
        return vocab[padToken] ?: 0
    }

    private fun basicTokenize(text: String): List<String> {
        val tokens = mutableListOf<String>()
        val normalizedText = text.lowercase()

        val words = whitespaceTokenizer.split(normalizedText)

        for (word in words) {
            if (word.isEmpty()) continue

            val matcher = basicTokenizer.matcher(word)
            var lastIndex = 0
            while (matcher.find()) {
                if (matcher.start() > lastIndex) {
                    tokens.add(word.substring(lastIndex, matcher.start()))
                }
                tokens.add(matcher.group())
                lastIndex = matcher.end()
            }
            if (lastIndex < word.length) {
                tokens.add(word.substring(lastIndex))
            }
        }
        return tokens.filter { it.isNotEmpty() }
    }


    private fun wordpieceTokenize(word: String): List<String> {
        if (word.length > maxInputCharsPerWord) {
            return listOf(unkToken)
        }

        var subTokens = mutableListOf<String>()
        var start = 0
        while (start < word.length) {
            var end = word.length
            var currentSubstr: String? = null
            while (start < end) {
                var substr = word.substring(start, end)
                if (start > 0) {
                    substr = "##$substr"
                }
                if (vocab.containsKey(substr)) {
                    currentSubstr = substr
                    break
                }
                end--
            }
            if (currentSubstr == null) {
                subTokens.add(unkToken)
                break
            }
            subTokens.add(currentSubstr)
            start = end
        }
        return subTokens
    }
}
