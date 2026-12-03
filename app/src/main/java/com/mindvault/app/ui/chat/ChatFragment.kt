package com.mindvault.app.ui.chat

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.AnimationUtils
import android.view.inputmethod.EditorInfo
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.edit
import androidx.core.content.ContextCompat
import androidx.core.widget.addTextChangedListener
import androidx.fragment.app.Fragment
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import androidx.recyclerview.widget.DefaultItemAnimator
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.mindvault.app.databinding.FragmentChatBinding
import com.mindvault.app.viewmodel.MindVaultChatViewModel
import org.koin.androidx.viewmodel.ext.android.viewModel
import java.util.Locale

class ChatFragment : Fragment() {

    private var _binding: FragmentChatBinding? = null
    private val binding get() = _binding!!

    private val chatViewModel: MindVaultChatViewModel by viewModel()
    private val chatAdapter = ChatAdapter()
    private var hasHandledInitialPrompt = false

    private lateinit var speechRecognizer: SpeechRecognizer
    private var textToSpeech: TextToSpeech? = null
    private var thinkingDotsStep: Int = 0
    private val thinkingDotsRunnable = object : Runnable {
        override fun run() {
            val currentBinding = _binding ?: return
            val dots = when (thinkingDotsStep % 3) {
                0 -> "."
                1 -> ".."
                else -> "..."
            }
            currentBinding.typingIndicatorText.text = "Thinking$dots"
            thinkingDotsStep++
            currentBinding.typingIndicatorText.postDelayed(this, 360L)
        }
    }

    private val requestRecordAudioPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted: Boolean ->
        if (isGranted) startSpeechToText()
        else Toast.makeText(requireContext(), "RECORD_AUDIO permission denied.", Toast.LENGTH_SHORT).show()
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentChatBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        initSpeechToText()
        setupChatRecyclerView()
        setupMessageInput()
        setupNewChatAction()
        setupQuickPrompts()
        observeViewModel()
        setupActionClickListener()
        handleInitialPromptIfPresent(savedInstanceState == null)
        setupFirstOpenTip()
    }

    private fun setupFirstOpenTip() {
        val prefs = requireContext().getSharedPreferences("app_prefs", 0)
        val showTip = !prefs.getBoolean(KEY_CHAT_TIP_DONE, false)
        if (showTip) {
            binding.chatTipCard.visibility = View.VISIBLE
            binding.chatTipCard.startAnimation(
                AnimationUtils.loadAnimation(requireContext(), com.mindvault.app.R.anim.enter_fade_up)
            )
        } else {
            binding.chatTipCard.visibility = View.GONE
        }
        binding.dismissChatTipButton.setOnClickListener {
            prefs.edit { putBoolean(KEY_CHAT_TIP_DONE, true) }
            val card = binding.chatTipCard
            card.startAnimation(AnimationUtils.loadAnimation(requireContext(), com.mindvault.app.R.anim.exit_fade_down))
            card.postDelayed({ if (_binding != null) card.visibility = View.GONE }, 180L)
        }
    }

    private fun initSpeechToText() {
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(requireContext())
        speechRecognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                binding.messageEditText.hint = "Listening..."
            }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {
                binding.messageEditText.hint = "Type your message…"
            }
            override fun onError(error: Int) {
                Toast.makeText(requireContext(), "Voice input error", Toast.LENGTH_SHORT).show()
                binding.messageEditText.hint = "Type your message…"
            }
            override fun onResults(results: Bundle?) {
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                if (!matches.isNullOrEmpty()) {
                    binding.messageEditText.setText(matches[0])
                    chatViewModel.sendMessage(matches[0])
                }
                binding.messageEditText.hint = "Type your message…"
            }
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        binding.micButton.setOnClickListener { checkAudioPermissionAndStartSTT() }
    }

    private fun checkAudioPermissionAndStartSTT() {
        if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestRecordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            startSpeechToText()
        }
    }

    private fun startSpeechToText() {
        val speechIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        speechRecognizer.startListening(speechIntent)
    }

    private fun initTextToSpeech() {
        // Voice output is opt-in; do not auto-speak every message by default.
        textToSpeech = TextToSpeech(requireContext()) { status ->
            if (status == TextToSpeech.SUCCESS) {
                textToSpeech?.language = Locale.getDefault()
            }
        }
    }

    private fun setupChatRecyclerView() {
        binding.chatRecyclerView.apply {
            layoutManager = LinearLayoutManager(requireContext()).apply { stackFromEnd = true }
            adapter = chatAdapter
            itemAnimator = DefaultItemAnimator().apply {
                addDuration = 180L
                moveDuration = 180L
                changeDuration = 120L
                removeDuration = 120L
            }
        }
    }

    private fun setupMessageInput() {
        binding.sendButton.setOnClickListener {
            if (chatViewModel.isLoading.value == true) {
                chatViewModel.stopGenerating()
                return@setOnClickListener
            }
            submitCurrentMessage()
        }
        binding.messageEditText.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND && chatViewModel.isLoading.value != true) {
                submitCurrentMessage()
                true
            } else {
                false
            }
        }
        binding.messageEditText.addTextChangedListener { updateComposerState() }
        updateComposerState()
    }

    private fun setupNewChatAction() {
        binding.newChatButton.setOnClickListener {
            if (chatViewModel.isLoading.value == true) {
                chatViewModel.stopGenerating()
            }
            MaterialAlertDialogBuilder(requireContext())
                .setTitle("Start a new chat?")
                .setMessage("This clears the current conversation from this thread.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("New chat") { _, _ ->
                    chatViewModel.clearHistory()
                    binding.messageEditText.text?.clear()
                    binding.messageEditText.requestFocus()
                }
                .show()
        }
    }

    private fun setupQuickPrompts() {
        binding.promptTripChip.setOnClickListener {
            sendPrompt("Plan my trip this week from my calendar and messages")
        }
        binding.promptPhotosChip.setOnClickListener {
            sendPrompt("Show me photos near a river")
        }
        binding.promptMessagesChip.setOnClickListener {
            sendPrompt("Any unread important messages?")
        }
        binding.promptDayChip.setOnClickListener {
            sendPrompt("What matters today from my calendar, photos, and recent messages?")
        }
        binding.resumeSessionChip.setOnClickListener {
            val summary = chatViewModel.resumeSessionSummary.value
            if (!summary.isNullOrBlank()) {
                sendPrompt("Continue our previous conversation about: $summary")
            }
            chatViewModel.dismissResumeSessionPrompt()
        }
    }

    private fun sendPrompt(prompt: String) {
        binding.messageEditText.setText(prompt)
        binding.messageEditText.setSelection(prompt.length)
        chatViewModel.sendMessage(prompt)
        binding.messageEditText.text?.clear()
    }

    private fun handleInitialPromptIfPresent(isFreshCreate: Boolean) {
        if (!isFreshCreate || hasHandledInitialPrompt) return
        val prompt = arguments?.getString("initialPrompt").orEmpty().trim()
        if (prompt.isNotBlank()) {
            hasHandledInitialPrompt = true
            sendPrompt(prompt)
        }
    }

    private fun observeViewModel() {
        chatViewModel.conversationHistory.observe(viewLifecycleOwner) { history ->
            chatAdapter.submitList(history)
            if (history.isEmpty()) {
                binding.emptyStateChatView.visibility = View.VISIBLE
                binding.chatRecyclerView.visibility = View.GONE
            } else {
                binding.emptyStateChatView.visibility = View.GONE
                binding.chatRecyclerView.visibility = View.VISIBLE
                binding.chatRecyclerView.post {
                    binding.chatRecyclerView.smoothScrollToPosition(history.size - 1)
                }
            }
            // Auto-read responses is disabled by default to avoid speaking every message.
        }

        chatViewModel.currentDialogueGoal.observe(viewLifecycleOwner) { goal ->
            if (goal.isNullOrBlank()) {
                binding.dialogueGoalChip.visibility = View.GONE
            } else {
                binding.dialogueGoalChip.text = "Goal: $goal"
                binding.dialogueGoalChip.visibility = View.VISIBLE
            }
        }

        chatViewModel.resumeSessionSummary.observe(viewLifecycleOwner) { summary ->
            if (summary.isNullOrBlank()) {
                binding.resumeSessionChip.visibility = View.GONE
            } else {
                binding.resumeSessionChip.text = "Resume: $summary"
                binding.resumeSessionChip.visibility = View.VISIBLE
            }
        }

        chatViewModel.isLoading.observe(viewLifecycleOwner) { isLoading ->
            updateComposerState()
            binding.sendButton.text = if (isLoading) "Stop" else "Send"
            binding.messageEditText.isEnabled = !isLoading
            binding.micButton.isEnabled = !isLoading
            binding.loadingIndicator.visibility = if (isLoading) View.VISIBLE else View.GONE
            binding.typingIndicatorText.visibility = if (isLoading) View.VISIBLE else View.GONE
            if (isLoading) {
                startThinkingDots()
                binding.typingIndicatorText.alpha = 0.35f
                binding.typingIndicatorText.animate()
                    .alpha(1f)
                    .setDuration(360L)
                    .setInterpolator(FastOutSlowInInterpolator())
                    .start()
            } else {
                stopThinkingDots()
            }
        }
    }

    private fun startThinkingDots() {
        thinkingDotsStep = 0
        binding.typingIndicatorText.removeCallbacks(thinkingDotsRunnable)
        binding.typingIndicatorText.post(thinkingDotsRunnable)
    }

    private fun stopThinkingDots() {
        binding.typingIndicatorText.removeCallbacks(thinkingDotsRunnable)
        binding.typingIndicatorText.text = "Thinking..."
    }

    private fun setupActionClickListener() {
        chatAdapter.onActionClickListener = { action ->
            handleSuggestedAction(action)
        }
        chatAdapter.onEditUserMessageListener = { message ->
            binding.messageEditText.setText(message)
            binding.messageEditText.setSelection(message.length)
            binding.messageEditText.requestFocus()
        }
        chatAdapter.onRetryUserMessageListener = { message ->
            chatViewModel.sendMessage(message)
        }
    }

    private fun handleSuggestedAction(action: String) {
        try {
            when {
                action.startsWith("CALL:") -> {
                    val number = action.substringAfter("CALL:").trim()
                    if (number.isBlank()) return
                    val intent = Intent(Intent.ACTION_DIAL).apply {
                        data = Uri.parse("tel:$number")
                    }
                    startActivity(intent)
                }

                action.startsWith("MESSAGE:") -> {
                    val number = action.substringAfter("MESSAGE:").trim()
                    if (number.isBlank()) return
                    val intent = Intent(Intent.ACTION_SENDTO).apply {
                        data = Uri.parse("smsto:$number")
                    }
                    startActivity(intent)
                }

                action.startsWith("OPEN:") -> {
                    // Format: OPEN:<label>|<uri>|<mime?>
                    val payload = action.substringAfter("OPEN:").trim()
                    val parts = payload.split("|")
                    val uriString = parts.getOrNull(1)?.trim().orEmpty()
                    val mime = parts.getOrNull(2)?.trim()?.takeIf { it.isNotBlank() }
                    if (uriString.isBlank()) return
                    val uri = Uri.parse(uriString)
                    val intent = Intent(Intent.ACTION_VIEW).apply {
                        if (mime != null) {
                            setDataAndType(uri, mime)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        } else {
                            data = uri
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                    }
                    startActivity(intent)
                }

                action.startsWith("SUGGEST:") -> {
                    // Format: SUGGEST:<label>|<query>
                    val payload = action.substringAfter("SUGGEST:").trim()
                    val parts = payload.split("|")
                    val label = parts.getOrNull(0)?.trim().orEmpty()
                    val query = parts.getOrNull(1)?.trim().orEmpty()
                    when {
                        label.equals("Search my phone", ignoreCase = true) -> {
                            chatViewModel.recordIntentFeedback(preferSearch = true)
                        }
                        label.equals("Just chat with me", ignoreCase = true) -> {
                            chatViewModel.recordIntentFeedback(preferSearch = false)
                        }
                    }
                    if (query.isNotBlank()) {
                        sendPrompt(query)
                    }
                }

                else -> {
                    Toast.makeText(requireContext(), action, Toast.LENGTH_SHORT).show()
                }
            }
        } catch (e: Exception) {
            Toast.makeText(requireContext(), "Couldn't perform action.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun submitCurrentMessage() {
        val message = binding.messageEditText.text?.toString().orEmpty()
        if (message.isBlank()) return
        chatViewModel.sendMessage(message)
        binding.messageEditText.text?.clear()
        updateComposerState()
    }

    private fun updateComposerState() {
        val isLoading = chatViewModel.isLoading.value == true
        val hasMessage = _binding?.messageEditText?.text?.isNotBlank() == true
        binding.sendButton.isEnabled = isLoading || hasMessage
        binding.sendButton.alpha = if (binding.sendButton.isEnabled) 1f else 0.55f
    }

    override fun onDestroyView() {
        super.onDestroyView()
        binding.typingIndicatorText.removeCallbacks(thinkingDotsRunnable)
        speechRecognizer.destroy()
        textToSpeech?.stop()
        textToSpeech?.shutdown()
        textToSpeech = null
        _binding = null
    }

    companion object {
        private const val KEY_CHAT_TIP_DONE = "chat_tip_done"
    }
}
