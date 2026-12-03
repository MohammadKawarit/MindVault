package com.mindvault.app.ui.chat

import android.animation.ValueAnimator
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.mindvault.app.R
import com.mindvault.domain.model.ConversationTurn
import com.mindvault.domain.model.Role
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ChatAdapter : ListAdapter<ConversationTurn, RecyclerView.ViewHolder>(ChatDiffCallback()) {

    var onActionClickListener: ((String) -> Unit)? = null
    var onEditUserMessageListener: ((String) -> Unit)? = null
    var onRetryUserMessageListener: ((String) -> Unit)? = null
    private val expandedToolDetails = mutableSetOf<Long>()
    private val animatedAgentMessages = mutableSetOf<Long>()

    companion object {
        private const val VIEW_TYPE_USER = 1
        private const val VIEW_TYPE_AGENT = 2
        private val timeFormat = SimpleDateFormat("hh:mm a", Locale.getDefault())
    }

    override fun getItemViewType(position: Int): Int {
        return when (getItem(position).role) {
            Role.USER -> VIEW_TYPE_USER
            Role.AGENT -> VIEW_TYPE_AGENT
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        return when (viewType) {
            VIEW_TYPE_USER -> {
                val view = LayoutInflater.from(parent.context)
                    .inflate(R.layout.item_chat_message_user, parent, false)
                UserMessageViewHolder(view)
            }
            VIEW_TYPE_AGENT -> {
                val view = LayoutInflater.from(parent.context)
                    .inflate(R.layout.item_chat_message_agent, parent, false)
                AgentMessageViewHolder(view)
            }
            else -> throw IllegalArgumentException("Invalid view type")
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val message = getItem(position)
        val nextMessage = if (position < itemCount - 1) getItem(position + 1) else null
        val showTimestamp = nextMessage == null ||
            nextMessage.role != message.role ||
            (nextMessage.timestamp - message.timestamp) > 2 * 60 * 1000
        val latestUserTimestamp = currentList.lastOrNull { it.role == Role.USER }?.timestamp
        when (holder) {
            is UserMessageViewHolder -> holder.bind(
                message = message,
                showTimestamp = showTimestamp,
                isLatestUser = message.role == Role.USER && message.timestamp == latestUserTimestamp,
                onEdit = onEditUserMessageListener,
                onRetry = onRetryUserMessageListener
            )
            is AgentMessageViewHolder -> holder.bind(
                message = message,
                onActionClickListener = onActionClickListener,
                showTimestamp = showTimestamp,
                shouldAnimateText = position == itemCount - 1 && message.role == Role.AGENT,
                isToolDetailsExpanded = expandedToolDetails.contains(message.timestamp),
                onToggleToolDetails = { timestamp ->
                    if (!expandedToolDetails.add(timestamp)) {
                        expandedToolDetails.remove(timestamp)
                    }
                    notifyItemChanged(position)
                },
                markAnimated = { timestamp -> animatedAgentMessages.add(timestamp) },
                hasAnimatedBefore = animatedAgentMessages.contains(message.timestamp)
            )
        }
    }

    class UserMessageViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val messageTextView: TextView = itemView.findViewById(R.id.message_text_user)
        private val timestampTextView: TextView = itemView.findViewById(R.id.timestamp_text_user)
        private val lastUserActionsRow: LinearLayout = itemView.findViewById(R.id.last_user_actions_row)
        private val editLastMessageButton: Button = itemView.findViewById(R.id.edit_last_message_button)
        private val retryLastMessageButton: Button = itemView.findViewById(R.id.retry_last_message_button)

        fun bind(
            message: ConversationTurn,
            showTimestamp: Boolean,
            isLatestUser: Boolean,
            onEdit: ((String) -> Unit)?,
            onRetry: ((String) -> Unit)?
        ) {
            messageTextView.text = message.content
            timestampTextView.text = timeFormat.format(Date(message.timestamp))
            timestampTextView.visibility = if (showTimestamp) View.VISIBLE else View.GONE
            lastUserActionsRow.isVisible = isLatestUser
            editLastMessageButton.setOnClickListener(if (isLatestUser) View.OnClickListener { onEdit?.invoke(message.content) } else null)
            retryLastMessageButton.setOnClickListener(if (isLatestUser) View.OnClickListener { onRetry?.invoke(message.content) } else null)
        }
    }

    class AgentMessageViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val messageTextView: TextView = itemView.findViewById(R.id.message_text_agent)
        private val usedToolsTextView: TextView = itemView.findViewById(R.id.used_tools_text)
        private val toolDetailsToggleTextView: TextView = itemView.findViewById(R.id.tool_details_toggle_text)
        private val toolTraceTextView: TextView = itemView.findViewById(R.id.tool_trace_text)
        private val actionButton: Button = itemView.findViewById(R.id.action_button)
        private val actionChipGroup: ChipGroup = itemView.findViewById(R.id.action_chip_group)
        private val timestampTextView: TextView = itemView.findViewById(R.id.timestamp_text_agent)
        private val imageSourcesRecyclerView: RecyclerView = itemView.findViewById(R.id.image_sources_recycler_view)
        private val sourcesRecyclerView: RecyclerView = itemView.findViewById(R.id.sources_recycler_view)
        private val sourcesAdapter = SourceInfoAdapter()
        private val imageSourcesAdapter = ImageSourceThumbnailAdapter { src ->
            // Reuse the same action pipeline used by chips/buttons.
            onActionClickListener?.invoke("OPEN:Open photo|${src.uri}|${src.mimeType}")
        }
        private var onActionClickListener: ((String) -> Unit)? = null
        private var currentTextAnimator: ValueAnimator? = null
        private var boundMessageTimestamp: Long = Long.MIN_VALUE

        init {
            sourcesRecyclerView.layoutManager = LinearLayoutManager(itemView.context)
            sourcesRecyclerView.adapter = sourcesAdapter

            imageSourcesRecyclerView.layoutManager =
                LinearLayoutManager(itemView.context, LinearLayoutManager.HORIZONTAL, false)
            imageSourcesRecyclerView.adapter = imageSourcesAdapter
        }

        fun bind(
            message: ConversationTurn,
            onActionClickListener: ((String) -> Unit)?,
            showTimestamp: Boolean,
            shouldAnimateText: Boolean,
            isToolDetailsExpanded: Boolean,
            onToggleToolDetails: (Long) -> Unit,
            markAnimated: (Long) -> Unit,
            hasAnimatedBefore: Boolean
        ) {
            this.onActionClickListener = onActionClickListener
            boundMessageTimestamp = message.timestamp
            timestampTextView.text = timeFormat.format(Date(message.timestamp))
            timestampTextView.visibility = if (showTimestamp) View.VISIBLE else View.GONE

            val parsed = parseSuggestedAction(message.suggestedAction)
            val shouldProgressivelyReveal = shouldAnimateText && !hasAnimatedBefore && message.content.length > 18
            if (shouldProgressivelyReveal) {
                hideAssistiveContent()
            }

            bindMessageContent(
                content = message.content,
                shouldAnimate = shouldProgressivelyReveal,
                onAnimationComplete = {
                    if (boundMessageTimestamp == message.timestamp) {
                        markAnimated(message.timestamp)
                        bindAssistiveContent(
                            message = message,
                            parsed = parsed,
                            isToolDetailsExpanded = isToolDetailsExpanded,
                            onToggleToolDetails = onToggleToolDetails,
                            onActionClickListener = onActionClickListener
                        )
                    }
                }
            )

            if (!shouldProgressivelyReveal) {
                bindAssistiveContent(
                    message = message,
                    parsed = parsed,
                    isToolDetailsExpanded = isToolDetailsExpanded,
                    onToggleToolDetails = onToggleToolDetails,
                    onActionClickListener = onActionClickListener
                )
            }
        }

        private fun bindMessageContent(content: String, shouldAnimate: Boolean, onAnimationComplete: () -> Unit) {
            currentTextAnimator?.cancel()
            currentTextAnimator = null
            messageTextView.animate().cancel()
            if (!shouldAnimate) {
                messageTextView.text = content
                onAnimationComplete()
                return
            }
            val target = content
            val duration = (target.length * 14L).coerceIn(200L, 1200L)
            currentTextAnimator = ValueAnimator.ofInt(0, target.length).apply {
                this.duration = duration
                addUpdateListener { anim ->
                    val end = (anim.animatedValue as Int).coerceIn(0, target.length)
                    messageTextView.text = target.substring(0, end)
                }
                doOnEnd {
                    messageTextView.text = target
                    currentTextAnimator = null
                    onAnimationComplete()
                }
                start()
            }
        }

        private fun bindAssistiveContent(
            message: ConversationTurn,
            parsed: ParsedSuggestedAction,
            isToolDetailsExpanded: Boolean,
            onToggleToolDetails: (Long) -> Unit,
            onActionClickListener: ((String) -> Unit)?
        ) {
            bindUsedTools(parsed.tools, isToolDetailsExpanded, onToggleToolDetails, message.timestamp)
            bindActions(parsed.actions, onActionClickListener)
            bindSources(message)
            fadeInAssistiveContent()
        }

        private fun bindSources(message: ConversationTurn) {
            message.sourceInfo?.let { sources ->
                if (sources.isNotEmpty()) {
                    val images = sources.filter { it.mimeType.startsWith("image/") }.take(12)
                    val nonImages = sources.filterNot { it.mimeType.startsWith("image/") }

                    if (images.isNotEmpty()) {
                        imageSourcesRecyclerView.visibility = View.VISIBLE
                        imageSourcesAdapter.submitList(images)
                    } else {
                        imageSourcesRecyclerView.visibility = View.GONE
                        imageSourcesAdapter.submitList(emptyList())
                    }

                    if (nonImages.isNotEmpty()) {
                        sourcesRecyclerView.visibility = View.VISIBLE
                        sourcesAdapter.submitList(nonImages)
                    } else {
                        sourcesRecyclerView.visibility = View.GONE
                        sourcesAdapter.submitList(emptyList())
                    }
                } else {
                    imageSourcesRecyclerView.visibility = View.GONE
                    sourcesRecyclerView.visibility = View.GONE
                    imageSourcesAdapter.submitList(emptyList())
                }
            } ?: run {
                imageSourcesRecyclerView.visibility = View.GONE
                sourcesRecyclerView.visibility = View.GONE
                imageSourcesAdapter.submitList(emptyList())
            }
        }

        private fun hideAssistiveContent() {
            usedToolsTextView.visibility = View.GONE
            toolDetailsToggleTextView.visibility = View.GONE
            toolTraceTextView.visibility = View.GONE
            actionChipGroup.visibility = View.GONE
            imageSourcesRecyclerView.visibility = View.GONE
            sourcesRecyclerView.visibility = View.GONE
        }

        private fun fadeInAssistiveContent() {
            listOf<View>(
                usedToolsTextView,
                toolDetailsToggleTextView,
                toolTraceTextView,
                actionChipGroup,
                imageSourcesRecyclerView,
                sourcesRecyclerView
            ).forEach { view ->
                if (view.visibility == View.VISIBLE) {
                    view.alpha = 0f
                    view.animate().alpha(1f).setDuration(180L).start()
                }
            }
        }

        private fun bindActions(actions: List<String>, onActionClickListener: ((String) -> Unit)?) {
            actionChipGroup.removeAllViews()

            if (actions.isEmpty()) {
                actionChipGroup.visibility = View.GONE
                actionButton.visibility = View.GONE
                actionButton.setOnClickListener(null)
                return
            }

            // Prefer chips (multi-action). If there's exactly one legacy action, keep button hidden.
            actionButton.visibility = View.GONE
            actionButton.setOnClickListener(null)

            actions.take(6).forEach { action ->
                val chip = Chip(itemView.context).apply {
                    setEnsureMinTouchTargetSize(true)
                    isClickable = true
                    isCheckable = false
                    text = when {
                        action.startsWith("CALL:") -> "Call ${action.substringAfter("CALL:").trim()}"
                        action.startsWith("MESSAGE:") -> "Message ${action.substringAfter("MESSAGE:").trim()}"
                        action.startsWith("SUGGEST:") -> {
                            // Format: SUGGEST:<label>|<query>
                            val payload = action.substringAfter("SUGGEST:").trim()
                            val label = payload.substringBefore("|").trim()
                            if (label.isNotBlank()) label else "Did you mean this?"
                        }
                        action.startsWith("OPEN:") -> {
                            // Format: OPEN:<label>|<uri>|<mime?>
                            val payload = action.substringAfter("OPEN:").trim()
                            val label = payload.substringBefore("|").trim()
                            if (label.isNotBlank()) label else "Open"
                        }
                        else -> action
                    }
                    setOnClickListener { onActionClickListener?.invoke(action) }
                }
                actionChipGroup.addView(chip)
            }
            actionChipGroup.visibility = View.VISIBLE
        }

        private fun bindUsedTools(
            tools: List<String>,
            isExpanded: Boolean,
            onToggle: (Long) -> Unit,
            messageTimestamp: Long
        ) {
            if (tools.isEmpty()) {
                usedToolsTextView.visibility = View.GONE
                toolDetailsToggleTextView.visibility = View.GONE
                usedToolsTextView.text = ""
                toolTraceTextView.visibility = View.GONE
                toolTraceTextView.text = ""
                return
            }
            usedToolsTextView.text = "Used: ${tools.joinToString(", ")}"
            usedToolsTextView.visibility = View.VISIBLE
            toolDetailsToggleTextView.visibility = View.VISIBLE
            usedToolsTextView.text = "I checked: ${tools.joinToString(", ")}"
            toolDetailsToggleTextView.text = if (isExpanded) "Hide how I found this" else "How I found this"
            toolDetailsToggleTextView.setOnClickListener { onToggle(messageTimestamp) }
            val traceNodes = tools.map { normalizeToolToTraceToken(it) } + "answer"
            toolTraceTextView.text = "Search path: ${traceNodes.joinToString(" -> ")}"
            toolTraceTextView.visibility = if (isExpanded) View.VISIBLE else View.GONE
        }

        private fun normalizeToolToTraceToken(toolLabel: String): String {
            val value = toolLabel.trim().lowercase(Locale.getDefault())
            return when (value) {
                "photos" -> "photo_search"
                "videos" -> "video_search"
                "messages" -> "message_search"
                "contacts" -> "contact_lookup"
                "calendar" -> "event_lookup"
                "calls" -> "call_history"
                else -> value.replace(" ", "_")
            }
        }

        private fun parseSuggestedAction(rawSuggestedAction: String?): ParsedSuggestedAction {
            if (rawSuggestedAction.isNullOrBlank()) return ParsedSuggestedAction(emptyList(), emptyList())

            val tools = mutableListOf<String>()
            val actions = mutableListOf<String>()
            rawSuggestedAction
                .lineSequence()
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .forEach { line ->
                    if (line.startsWith("__TOOLS__:", ignoreCase = true)) {
                        val payload = line.substringAfter(":")
                        payload.split(",")
                            .map { it.trim() }
                            .filter { it.isNotBlank() }
                            .forEach { tool ->
                                tools.add(
                                    when (tool.lowercase(Locale.getDefault())) {
                                        "photo_search" -> "Photos"
                                        "message_search" -> "Messages"
                                        "contact_lookup" -> "Contacts"
                                        "event_lookup" -> "Calendar"
                                        "call_history" -> "Calls"
                                        "video_search" -> "Videos"
                                        else -> tool.replace("_", " ")
                                    }
                                )
                            }
                    } else {
                        actions.add(line)
                    }
                }

            return ParsedSuggestedAction(actions = actions, tools = tools.distinct())
        }
    }
}

private fun ValueAnimator.doOnEnd(block: () -> Unit) {
    addListener(object : android.animation.Animator.AnimatorListener {
        override fun onAnimationStart(animation: android.animation.Animator) = Unit
        override fun onAnimationEnd(animation: android.animation.Animator) = block()
        override fun onAnimationCancel(animation: android.animation.Animator) = Unit
        override fun onAnimationRepeat(animation: android.animation.Animator) = Unit
    })
}

private data class ParsedSuggestedAction(
    val actions: List<String>,
    val tools: List<String>
)

class ChatDiffCallback : DiffUtil.ItemCallback<ConversationTurn>() {
    override fun areItemsTheSame(oldItem: ConversationTurn, newItem: ConversationTurn): Boolean {
        return oldItem.timestamp == newItem.timestamp && oldItem.role == newItem.role
    }

    override fun areContentsTheSame(oldItem: ConversationTurn, newItem: ConversationTurn): Boolean {
        return oldItem == newItem
    }
}
