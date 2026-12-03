package com.mindvault.benchmarking

import android.os.Debug
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

object BenchmarkRunner {

    private const val TAG = "MindVaultBenchmark"

    data class BenchmarkResult(
        val name: String,
        val durationMillis: Long? = null,
        val memoryUsedMB: Long? = null,
        val otherMetrics: Map<String, Any>? = null
    ) {
        fun toJson(): JSONObject {
            val json = JSONObject()
            json.put("name", name)
            durationMillis?.let { json.put("durationMillis", it) }
            memoryUsedMB?.let { json.put("memoryUsedMB", it) }
            otherMetrics?.let { metrics ->
                val metricsJson = JSONObject()
                metrics.forEach { (key, value) -> metricsJson.put(key, value) }
                json.put("otherMetrics", metricsJson)
            }
            return json
        }
    }

    private val results = mutableListOf<BenchmarkResult>()

    suspend fun <T> measureTime(name: String, block: suspend () -> T): T {
        val startTime = System.currentTimeMillis()
        val result = block()
        val endTime = System.currentTimeMillis()
        val duration = endTime - startTime
        Log.d(TAG, "$name took $duration ms")
        results.add(BenchmarkResult(name, durationMillis = duration))
        return result
    }

    suspend fun <T> measureMemory(name: String, block: suspend () -> T): T {
        // Force garbage collection to get a more accurate baseline
        Runtime.getRuntime().gc()
        val startMemory = Debug.getNativeHeapAllocatedSize()
        val result = block()
        Runtime.getRuntime().gc()
        val endMemory = Debug.getNativeHeapAllocatedSize()
        val memoryUsedMB = (endMemory - startMemory) / (1024 * 1024)
        Log.d(TAG, "$name used $memoryUsedMB MB")
        results.add(BenchmarkResult(name, memoryUsedMB = memoryUsedMB))
        return result
    }

    suspend fun <T> measureAll(name: String, block: suspend () -> T): T {
        val startTime = System.currentTimeMillis()
        Runtime.getRuntime().gc()
        val startMemory = Debug.getNativeHeapAllocatedSize()

        val result = block()

        Runtime.getRuntime().gc()
        val endTime = System.currentTimeMillis()
        val endMemory = Debug.getNativeHeapAllocatedSize()

        val duration = endTime - startTime
        val memoryUsedMB = (endMemory - startMemory) / (1024 * 1024)

        Log.d(TAG, "$name: Duration = ${duration} ms, Memory = ${memoryUsedMB} MB")
        results.add(BenchmarkResult(name, durationMillis = duration, memoryUsedMB = memoryUsedMB))
        return result
    }

    fun addResult(result: BenchmarkResult) {
        results.add(result)
    }

    fun clearResults() {
        results.clear()
    }

    fun generateReport(): String {
        val jsonArray = JSONArray()
        results.forEach { result ->
            jsonArray.put(result.toJson())
        }
        val report = JSONObject()
        report.put("timestamp", System.currentTimeMillis())
        report.put("benchmarks", jsonArray)
        return report.toString(2) // Pretty print
    }
}
