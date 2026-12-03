package com.mindvault.app

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.mindvault.app.databinding.ActivityPinSetupBinding
import com.mindvault.domain.repository.PreferenceRepository
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject

class PinSetupActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPinSetupBinding
    private val preferenceRepository: PreferenceRepository by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPinSetupBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.setPinButton.setOnClickListener {
            val newPin = binding.newPinInput.text.toString()
            val confirmPin = binding.confirmPinInput.text.toString()

            if (newPin.length != 4 || confirmPin.length != 4) {
                Toast.makeText(this, "PIN must be 4 digits", Toast.LENGTH_SHORT).show()
            } else if (newPin != confirmPin) {
                Toast.makeText(this, "PINs do not match", Toast.LENGTH_SHORT).show()
            } else {
                lifecycleScope.launch {
                    preferenceRepository.setHashedPin(newPin) // Storing plain PIN for simplicity
                    preferenceRepository.setPinEnabled(true)
                    Toast.makeText(this@PinSetupActivity, "PIN set successfully!", Toast.LENGTH_SHORT).show()
                    finish()
                }
            }
        }
    }
}
