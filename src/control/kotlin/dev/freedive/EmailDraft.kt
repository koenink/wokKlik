package dev.freedive

import android.content.ClipData
import android.content.Intent
import android.os.PersistableBundle
import androidx.core.net.toUri
import java.text.Normalizer

private const val WRITING_VERBS = "(?:draft|write|compose|prepare|create|put together)"
private val draftRequest = Regex(
    """^(?:please +)?(?:(?:can|could|would|will) you +)?(?:please +)?(?:help me +)?""" +
        """$WRITING_VERBS +(?:[\p{L}-]+,? +){0,6}e-?mail\b|""" +
        """^(?:请你?)?(?:帮我)?(?:给[\p{L} ]{1,16})?(?:写|起草|草拟|拟)""" +
        """(?:一?[封份个]\p{L}{0,8})?(?:电子)?邮件""",
    RegexOption.IGNORE_CASE
)
private val emailNoun = Regex("""\be-?mail\b""", RegexOption.IGNORE_CASE)
private val emailTopic = Regex("""\be-?mails?\b""", RegexOption.IGNORE_CASE)
private val deliveryRequest = Regex(
    """(?:[,.!?]|\b(?:and|then|also|next)\b)\s*(?:please\s+)?(?:send|post|deliver|forward|share|submit)\b|""" +
        """(?:并|然后|再|,|。)(?:发送|发给|转发)""", RegexOption.IGNORE_CASE
)
private val header = Regex(
    """^\s*(?:to|from|cc|bcc|reply-to|subject|content-type|attachment|收件人|抄送|密送|主题)\s*[:：]""",
    setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE)
)
private val emailAddress = Regex("""\be-?mail[ -]+address\b|(?:邮箱|邮件)地址""", RegexOption.IGNORE_CASE)
private val otherMailWriting = Regex(
    """(?:写|起草|拟).*邮件|邮件.*(?:写|起草|拟)|\b$WRITING_VERBS\b.*\be-?mails?\b""",
    RegexOption.IGNORE_CASE
)

// Normalize pasted punctuation only for checks. Keep the original for display and drafting.
private fun String.mailCheckText() = Normalizer.normalize(this, Normalizer.Form.NFKC).replace('\u2010', '-')

internal fun wantsEmailDraft(goal: String) = draftRequest.containsMatchIn(goal.mailCheckText())

// An answer can mention email without disclosing an address.
internal fun safeReplyText(line: String): Boolean {
    val text = line.mailCheckText()
    return !privateControl(emailTopic.replace(text, "draft")) &&
        !privateAnswer.containsMatchIn(text) && !emailAddress.containsMatchIn(text)
}

internal fun safeAgentText(goal: String): Boolean {
    val text = goal.mailCheckText()
    if (!draftRequest.containsMatchIn(text)) {
        if (otherMailWriting.containsMatchIn(text)) return false
        if (!emailTopic.containsMatchIn(text)) return !privateControl(text)
        return safeReplyText(text) && !header.containsMatchIn(text) && !deliveryRequest.containsMatchIn(text)
    }
    // Only the word naming the draft is exempt from the protected-label check.
    return !privateControl(text.replaceFirst(emailNoun, "draft")) &&
        !privateAnswer.containsMatchIn(text) && !emailAddress.containsMatchIn(text) &&
        !deliveryRequest.containsMatchIn(text) && !header.containsMatchIn(text)
}

internal const val DRAFT_SUBJECT_LIMIT = 96
internal const val DRAFT_BODY_LIMIT = 1200

internal fun validDraftPart(value: String, subject: Boolean): Boolean {
    val limit = if (subject) DRAFT_SUBJECT_LIMIT else DRAFT_BODY_LIMIT
    if (value != value.trim() || value.length !in 1..limit) return false
    val breaks = if (subject) 0 else 14
    val text = value.mailCheckText()
    if (value.count { it == '\n' } > breaks || header.containsMatchIn(text)) return false
    val line = text.replace('\n', ' ')
    return line.isVisibleValue(limit) && safeReplyText(line)
}

internal fun AgentAction.Draft.clip(): ClipData = ClipData.newPlainText(null, "$subject\n\n$body").apply {
    description.extras = PersistableBundle().apply {
        // Android 12 supports the key but does not expose the API 33 constant.
        putBoolean("android.content.extra.IS_SENSITIVE", true)
    }
}

internal fun AgentAction.Draft.mailIntent() = Intent(Intent.ACTION_SENDTO, "mailto:".toUri())
    .putExtra(Intent.EXTRA_SUBJECT, subject)
    .putExtra(Intent.EXTRA_TEXT, body)
    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
