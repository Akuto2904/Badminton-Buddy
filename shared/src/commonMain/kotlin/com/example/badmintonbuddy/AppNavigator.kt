package com.example.badmintonbuddy

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The five tabs, in the order they are shown. */
enum class AppTab(val label: String) {
    TODAY("Today"),
    TRAIN("Train"),
    MATCH("Match"),
    LEARN("Learn"),
    YOU("You");

    companion object {
        fun fromName(name: String?): AppTab? = entries.firstOrNull { it.name == name }
    }
}

/**
 * Where the player is: the tab on show, and the sub-screens open in every tab, so each is still there on
 * return. A sub-screen is named by its destination (the `…_DESTINATION` constants). Nothing here changes;
 * every move returns the next state.
 *
 * A page opened from another tab, such as Progress from Today, opens in the tab it was tapped in, so Back
 * returns there.
 */
data class AppNavigator(
    val tab: AppTab = AppTab.TODAY,
    /** The open sub-screens of each tab, the one on show last. Tabs at their first screen are left out. */
    private val stacks: Map<AppTab, List<String>> = emptyMap()
) {
    /** The sub-screen on show, or null at the tab's first screen. */
    val screen: String? get() = stacks[tab]?.lastOrNull()

    /** False only on Today's first screen, where Back leaves the app. */
    val canGoBack: Boolean get() = screen != null || tab != AppTab.TODAY

    /** Opens a sub-screen in the tab on show. Opening the one already on show (a double tap) does nothing. */
    fun open(destination: String): AppNavigator =
        if (destination == screen) this else copy(stacks = stacks + (tab to stacks[tab].orEmpty() + destination))

    /** A tap on a tab: another tab opens where it was left, and the one on show goes to its first screen. */
    fun select(tapped: AppTab): AppNavigator = if (tapped == tab) goTo(tapped) else copy(tab = tapped)

    /** Opens [destination]'s first screen, closing whatever was open in that tab. */
    fun goTo(destination: AppTab): AppNavigator = copy(tab = destination, stacks = stacks - destination)

    /** Back: up within the tab, then to Today. Leaving the app from Today is up to the caller, see [canGoBack]. */
    fun back(): AppNavigator = if (screen != null) up() else copy(tab = AppTab.TODAY)

    /** A sub-screen's own Back button. Does nothing if [destination] has already gone, as on a double tap. */
    fun close(destination: String): AppNavigator = if (destination == screen) up() else this

    private fun up(): AppNavigator {
        val rest = stacks[tab].orEmpty().dropLast(1)
        return copy(stacks = if (rest.isEmpty()) stacks - tab else stacks + (tab to rest))
    }

    /** The app was opened, by its icon ([requested] is null) or from a notification. A drill comes first. */
    fun openedFor(requested: AppTab?, drillOnScreen: Boolean): AppNavigator = when {
        drillOnScreen -> goTo(AppTab.TRAIN)
        requested != null -> goTo(requested)
        else -> this
    }

    /** Names the screen on show, apart from the same screen open elsewhere. */
    val place: String get() = placeName(tab, stacks[tab].orEmpty().size, screen)

    /** Every screen that can be returned to: each tab's first screen and all open sub-screens. */
    val places: Set<String>
        get() = AppTab.entries.flatMapTo(HashSet()) { tab ->
            listOf(placeName(tab, 0, null)) + stacks[tab].orEmpty().mapIndexed { index, screen -> placeName(tab, index + 1, screen) }
        }

    private fun placeName(tab: AppTab, depth: Int, screen: String?) = "${tab.name}/$depth/${screen.orEmpty()}"

    /** For Android to keep while the app is closed to free memory: the tab, then each open screen as "TAB:destination". */
    fun save(): List<String> = listOf(tab.name) + stacks.flatMap { (tab, screens) -> screens.map { "${tab.name}:$it" } }

    companion object {
        /** Reads [save]. Anything it doesn't recognise is left out. */
        fun restore(saved: List<String>): AppNavigator {
            val stacks = saved.drop(1).mapNotNull { entry ->
                AppTab.fromName(entry.substringBefore(':'))?.let { it to entry.substringAfter(':') }
            }.groupBy({ it.first }, { it.second })
            return AppNavigator(AppTab.fromName(saved.firstOrNull()) ?: AppTab.TODAY, stacks)
        }
    }
}

/** A tab asked for from outside the app: a tapped notification. */
object TabRequests {
    private val waiting = MutableStateFlow<AppTab?>(null)
    val requested: StateFlow<AppTab?> = waiting.asStateFlow()

    fun request(tab: AppTab) { waiting.value = tab }
    fun done() { waiting.value = null }
}
