package rev

import androidx.compose.runtime.*
import org.jdom2.Element
import org.jdom2.filter.ElementFilter
import javax.swing.*

/** Two actual CodeBrowser tab groups. Never reparent a provider's Swing content by hand. */
internal class ViewPair(private val ui: Shell) {
    private val manager get() = ui.host.tool.windowManager
    private var opened: EvidenceView? = null
    private var original: Element? = null
    val comparing get() = original != null
    private var expected: List<String>? = null
    private var arranged = emptyList<EvidenceView>()
    var automatic by mutableStateOf(ui.prefs.getProperty("guide.pair", "true") == "true")
        private set

    private fun providers(root: Element) =
        root.getDescendants(ElementFilter("COMPONENT_INFO")).iterator().asSequence().toList()

    // Component titles, focus, window position and panel sizes are transient.
    private fun signature(root: Element) =
        root.getDescendants(ElementFilter()).iterator().asSequence().mapNotNull {
            when (it.name) {
                "COMPONENT_INFO" -> it.getAttributeValue("NAME") + "/" + it.getAttributeValue("ACTIVE")
                "COMPONENT_NODE" -> "tabs"
                "SPLIT_NODE" -> it.getAttributeValue("ORIENTATION") + it.getAttributeValue("DIVIDER_LOCATION")
                else -> null
            }
        }.toList()

    fun rememberLayout() {
        check(SwingUtilities.isEventDispatchThread())
        expected = signature(manager.saveWindowingDataToXml())
    }

    fun toggle() {
        automatic = !automatic
        ui.prefs["guide.pair"] = automatic.toString()
        ui.save()
        if (automatic) {
            rememberLayout()
            if (ui.desk.guide.follow) ui.desk.guide.frame?.let { ui.desk.guide.show(it) }
        } else arrange(null)
    }

    private fun install(root: Element) {
        val current = manager.saveWindowingDataToXml()
        for (name in listOf("X_POS", "Y_POS", "WIDTH", "HEIGHT", "EX_STATE"))
            root.setAttribute(name, current.getAttributeValue(name))
        manager.restoreWindowDataFromXml(Element("TOOL").addContent(root))
        rememberLayout()
    }

    fun arrange(frame: GuideFrame?) {
        check(SwingUtilities.isEventDispatchThread())
        val views = if (automatic) frame?.points?.primaryViews().orEmpty() else emptyList()
        val single = views.singleOrNull()?.takeIf { it.isTable }
        if (views.size < 2 && original == null && opened == null && single == null) {
            if (automatic) views.firstOrNull()?.let { ui.hiddenTab(it)?.let { tab -> tab.tabs.selectedIndex = tab.index } }
            return
        }
        var current = manager.saveWindowingDataToXml()
        if (expected != null && signature(current) != expected) {
            // A user moved the native splitter or rearranged the docks. Leave them alone.
            automatic = false
            opened = null
            original = null
            arranged = emptyList()
            return
        }
        val temporary = opened
        if (temporary != null && temporary != single) {
            ui.host.tool.getComponentProvider(temporary.provider)?.let { ui.host.tool.showComponentProvider(it, false) }
            opened = null
            rememberLayout()
            current = manager.saveWindowingDataToXml()
        }
        if (views.size < 2) {
            original?.let { install(it) }
            if (single != null) {
                if (ui.host.tool.getComponentProvider(single.provider)?.isVisible == false) opened = single
                activate(single)
                rememberLayout()
            }
            original = null
            arranged = emptyList()
            return
        }
        val all = views + frame?.points.orEmpty().map { it.view }.distinct().filterNot { it in views }
        if (all == arranged) {
            views.forEach { activate(it) }
            return
        }
        val before = original ?: current
        val layout = before.clone()
        val entries = providers(layout)
        val names = EvidenceView.entries.map { it.provider } + "Symbol Tree"
        if (entries.any { it.getAttributeValue("ACTIVE") == "true" && it.getAttributeValue("NAME") !in names }) return
        val slots = EvidenceView.entries.associateWith { view ->
            val provider = ui.host.tool.getComponentProvider(view.provider) ?: return
            entries.singleOrNull { it.getAttributeValue("NAME") == view.provider &&
                it.getAttributeValue("OWNER") == provider.owner } ?: return
        }
        val left = slots.getValue(EvidenceView.CODE).parentElement
        val right = slots.getValue(EvidenceView.LISTING).parentElement
        val split = left.parentElement
        if (left === right || split !== right.parentElement || split.name != "SPLIT_NODE") return
        if (slots.values.any { it.parentElement !== left && it.parentElement !== right }) return
        split.setAttribute("ORIENTATION", "HORIZONTAL").setAttribute("DIVIDER_LOCATION", "500")
        entries.filter { it.getAttributeValue("NAME") == "Symbol Tree" }.forEach { it.setAttribute("ACTIVE", "false") }
        slots.values.forEach { it.detach() }
        val ordered = all + EvidenceView.entries.filterNot { it in all }
        for (view in ordered) {
            val group = if (view == views.first()) left else right
            val item = slots.getValue(view)
            item.setAttribute("ACTIVE", (view in all).toString())
            group.addContent(item)
            if (view in views) group.setAttribute("TOP_INFO", group.indexOf(item).toString())
        }
        // Ghidra restores focus asynchronously. The old default (Listing) can otherwise
        // take the second tab back a frame after the requested providers become visible.
        val focus = slots.getValue(views.first())
        for (key in listOf("NAME", "OWNER", "TITLE")) {
            layout.setAttribute("FOCUSED_$key", focus.getAttributeValue(key))
        }
        if (original == null) original = before
        arranged = all
        install(layout)
    }

    fun activate(view: EvidenceView) {
        val provider = ui.host.tool.getComponentProvider(view.provider) ?: return
        if (provider.component.isShowing) return
        ui.hiddenTab(view)?.let {
            it.tabs.selectedIndex = it.index
            return
        }
        if (!provider.isVisible) ui.host.tool.showComponentProvider(provider, true)
        else ui.host.tool.toFront(provider)
    }
}
