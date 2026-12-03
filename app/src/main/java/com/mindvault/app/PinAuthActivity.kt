package com.mindvault.app

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.mindvault.app.databinding.ActivityPinAuthBinding
import com.mindvault.domain.repository.PreferenceRepository
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject

class PinAuthActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPinAuthBinding
    private val preferenceRepository: PreferenceRepository by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPinAuthBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.pinSubmitButton.setOnClickListener {
            val enteredPin = binding.pinInput.text.toString()
            if (enteredPin.length == 4) { // Assuming a 4-digit PIN for simplicity
                verifyPin(enteredPin)
            } else {
                Toast.makeText(this, "PIN must be 4 digits", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun verifyPin(enteredPin: String) {
        lifecycleScope.launch {
            val storedHashedPin = preferenceRepository.getHashedPin()
            // In a real app, hash the entered PIN and compare. For simplicity, direct compare.
            if (storedHashedPin == enteredPin) { // Placeholder for hashing comparison
                startActivity(Intent(this@PinAuthActivity, MainActivity::class.java))
                finish()
            } else {
                Toast.makeText(this@PinAuthActivity, "Incorrect PIN", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
