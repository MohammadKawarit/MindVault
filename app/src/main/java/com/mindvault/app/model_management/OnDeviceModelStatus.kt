package com.mindvault.app.model_management

import com.mindvault.domain.model.OnDeviceModelSlot

data class OnDeviceModelStatus(
    val slot: OnDeviceModelSlot,
    val ready: Boolean,
    val sourceLabel: String,
    val sizeBytes: Long,
    val detail: String,
    val resolvedFileName: String? = null
)
