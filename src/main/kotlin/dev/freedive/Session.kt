package dev.freedive

data class Item(val id: Int, val label: String, val enabled: Boolean = true)
data class Screen(val revision: Long, val visible: List<Item>)

sealed interface Action {
    data class Open(val item: Item) : Action
    data class Point(val item: Item) : Action
    data class Handoff(val destination: PhoneTask) : Action
    data class Timer(val seconds: Int) : Action
}

internal data class LaunchApp(val target: LaunchableApp) : Action

// Only a direct, complete request can use the Run button or a final transcript.
internal fun Action.canRunDirectly(command: Command?, timerRunning: Boolean): Boolean = when (this) {
    is Action.Open -> command is Command.Open
    is Action.Timer -> !timerRunning && command is Command.Timer
    is Action.Handoff -> destination is Destination && command is Command.Launch
    is Action.Point, is LaunchApp -> false
}

internal fun demoLabel(name: String): String = when (name) {
    "潮汐" -> "Tide"
    "珊瑚礁" -> "Reef"
    else -> name
}

fun Screen.unique(name: String): Item? {
    val item = visible.singleOrNull { it.label.equals(name, ignoreCase = true) } ?: return null
    return item.takeIf { it.enabled && visible.count { row -> row.id == it.id } == 1 }
}

class Session(private val now: () -> Long = { System.nanoTime() / 1_000_000 }) {
    companion object {
        const val LIFETIME_MS = 45_000L
    }

    private data class Preview(val command: String, val screen: Screen, val action: Action)
    private data class GuidedItem(val screen: Screen, val item: Item)
    private var pending: Preview? = null
    private var hint: GuideHint<GuidedItem>? = null
    private var createdAt = 0L
    val hasPendingWork: Boolean get() = pending != null || hint != null
    val isTimerPreview: Boolean get() = pending?.action is Action.Timer

    fun edit() { pending = null }

    internal fun draft(text: String?, screen: Screen, composingFrom: Int = -1): Item? {
        edit()
        hint = hint?.takeIf { text != null && it.target.screen == screen && it.accepts(text, composingFrom) }
        if (text == null || text.length < 3) return null
        val name = guideCommand(text).guideLabelName() ?: return null
        val item = screen.unique(demoLabel(name))
        if (item != null && hint?.target?.item != item) hint = null
        return item
    }

    fun cancel() {
        edit()
        hint = null
    }

    fun preview(command: String, screen: Screen): Action? = preview(ParsedRequest(command), screen)

    internal fun preview(request: ParsedRequest, screen: Screen, phrase: Destination? = null): Action? {
        val time = now()
        val previous = hint?.target?.takeIf { time - createdAt in 0 until LIFETIME_MS }
        cancel()
        createdAt = time
        if (isAppRequest(request.text)) return null
        val snapshot = screen.copy(visible = screen.visible.toList())
        val action = when (val parsed = request.command) {
            is Command.Guide -> {
                val target = snapshot.unique(demoLabel(parsed.name)) ?: return null
                hint = GuideHint(request.text, GuidedItem(snapshot, target))
                return Action.Point(target)
            }
            Command.FollowUp -> {
                if (previous == null || previous.screen != snapshot) return null
                Action.Open(previous.item)
            }
            is Command.Launch -> Action.Handoff(parsed.destination)
            is Command.Timer -> Action.Timer(parsed.seconds)
            is Command.Open -> Action.Open(snapshot.unique(demoLabel(parsed.name)) ?: return null)
            null -> Action.Handoff(phrase ?: return null)
            Command.Stop -> return null
        }
        pending = Preview(request.text, snapshot, action)
        return action
    }

    internal fun previewApp(command: String, screen: Screen, target: LaunchableApp): LaunchApp? {
        cancel()
        val name = requestedApp(command) ?: return null
        if (resolveApp(name, listOf(target)) != target) return null
        createdAt = now()
        val action = LaunchApp(target)
        pending = Preview(command, screen.copy(visible = screen.visible.toList()), action)
        return action
    }

    fun confirm(command: String, screen: Screen): Action? {
        val approval = pending
        cancel()
        if (now() - createdAt !in 0 until LIFETIME_MS) return null
        if (approval == null || approval.command != command || approval.screen != screen) return null
        val action = approval.action
        if (action is Action.Open && screen.unique(action.item.label) != action.item) return null
        return action
    }
}
