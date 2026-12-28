package dev.itszain.termuxfilemanager.features

/** Detect a response that promises the next action instead of performing it. */
internal object AgentContinuation {
    private val commitment = Regex(
        """^(?:(?:next(?: up)?[:,]?|now[:,]?)\s+)?(?:i\s*(?:['’]ll|will|am going to|['’]m going to)|let['’]s|let me|next step is to)\s+(?:now\s+|first\s+)?(?:check|inspect|read|look|search|review|edit|implement|fix|update|run|verify|test|build|create|investigate|continue|start|apply|open|compare|examine|trace|make|add|take|write|finish)\b""",
        RegexOption.IGNORE_CASE
    )
    private val arabicCommitment = Regex(
        """^(?:(?:هسه|الآن|وبعدين|بعدين|بعدها)\s+)?(?:(?:راح|رح)\s+(?:أ|ا|ن)|(?:سوف\s+|س)(?:أراجع|أفحص|أشوف|أكمل|أطبّق|أطبق|أختبر|أشغّل|أشغل|أبدأ|أعدل|أضيف|أصلح|أتحقق|أبحث|أفتح|أقرأ|أكتب|أقوم)|خليني\s+(?:أ|ا))"""
    )

    fun promisedAction(text: String): Boolean {
        val tail = text.trimEnd().lineSequence().lastOrNull()?.trim()?.trimStart('-', '*', ' ') ?: return false
        if (tail.length > 340 || tail.endsWith('?') || tail.endsWith('؟') || tail.endsWith("```")) return false
        if (Regex("""\b(?:if you|once you|when you|if needed|if requested)\b|إذا (?:تريد|تحب|توافق)|بعد موافقتك""",
                RegexOption.IGNORE_CASE).containsMatchIn(tail)) return false
        return commitment.containsMatchIn(tail) || arabicCommitment.containsMatchIn(tail)
    }
}
