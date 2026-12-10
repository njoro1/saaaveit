import QtQuick
import QtQuick.Controls
import QtQuick.Layouts
import "."
import "components"
import "pages"

// Application shell: 48px command bar, 64px icon rail, the page stack, and a
// 30px status bar. Pages are instantiated once and kept alive, so switching
// screens never loses state.
ApplicationWindow {
    id: window

    property int currentPage: 0
    // Set while the Settings page is capturing a chord: every application
    // shortcut has to stand down, or Ctrl+1 would navigate away mid-recording.
    property bool capturingShortcuts: false
    // Which action is being re-recorded, and the last complaint the bridge
    // made about a candidate chord ("Ctrl+X is already used by …", etc.).
    property string capturingAction: ""
    property string captureMessage: ""

    function startCapturing(action) {
        window.capturingShortcuts = true
        window.capturingAction = action
        window.captureMessage = ""
        keyCatcher.forceActiveFocus()
    }

    function finishCapturing() {
        window.capturingShortcuts = false
        window.capturingAction = ""
        window.captureMessage = ""
    }

    x: appBridge.windowX
    y: appBridge.windowY
    width: appBridge.windowWidth
    height: appBridge.windowHeight
    minimumWidth: 1080
    minimumHeight: 680
    visible: true
    title: "Saaaveit"
    color: Theme.background

    Binding { target: Theme; property: "themeName"; value: appBridge.themeName }
    Binding { target: Theme; property: "comfortable"; value: appBridge.comfortable }
    Binding { target: Theme; property: "reducedMotion"; value: appBridge.reducedMotion }
    Binding { target: Theme; property: "accentName"; value: appBridge.accentName }

    // A modal owns the keyboard, so the app's own chords are silent while one
    // is up — the same rule the reference applies to all three overlays.
    readonly property bool shortcutsLive: !palette.visible && !logDialog.visible
                                          && !window.capturingShortcuts

    function goTo(index) {
        window.currentPage = Math.max(0, Math.min(2, index))
    }

    function openLog() {
        logDialog.open()
    }

    // Jump to the Library and ask the question there. A command that destroys
    // nothing on its own is what the reference's palette does; the dialog is the
    // only way history is cleared.
    function askClearHistory() {
        window.goTo(1)
        Qt.callLater(function () {
            var page = stack.children.length > 1 ? stack.children[1] : null
            if (page !== null && page.openClearDialog !== undefined)
                page.openClearDialog()
        })
    }

    function runAction(action) {
        if (action === "inspect")
            appBridge.inspect()
        else if (action === "download")
            appBridge.runPrimaryAction()
        else if (action === "download_subtitle")
            appBridge.downloadSubtitleOnly()
        else if (action === "cancel")
            appBridge.cancelDownload()
        else if (action === "clear_queue")
            appBridge.clearQueue()
        else if (action === "open_folder")
            appBridge.openDownloadFolder()
        else if (action === "open_last")
            appBridge.openLastFile()
        else if (action === "view_log")
            window.openLog()
        else if (action === "open_log_file")
            appBridge.openDebugLog()
        else if (action === "toggle_theme")
            appBridge.toggleTheme()
        else if (action === "toggle_comfortable")
            appBridge.setComfortable(!appBridge.comfortable)
        else if (action === "toggle_reduced_motion")
            appBridge.setReducedMotion(!appBridge.reducedMotion)
        else if (action === "clear_history")
            // The palette does not clear anything on its own: it takes the user
            // to the Library, where the same confirm dialog the header button
            // opens is waiting.
            window.askClearHistory()
    }

    // ``shortcutMap`` is a notified property; ``shortcutFor()`` is a slot, so
    // binding a sequence to it read the value once and never updated again —
    // a re-recorded chord kept firing the old one until restart.
    Shortcut {
        sequence: appBridge.shortcutMap.goto_download
        enabled: window.shortcutsLive
        onActivated: window.goTo(0)
    }
    Shortcut {
        sequence: appBridge.shortcutMap.goto_library
        enabled: window.shortcutsLive
        onActivated: window.goTo(1)
    }
    Shortcut {
        sequence: appBridge.shortcutMap.goto_settings
        enabled: window.shortcutsLive
        onActivated: window.goTo(2)
    }
    Shortcut {
        sequence: appBridge.shortcutMap.palette
        enabled: !logDialog.visible && !window.capturingShortcuts
        onActivated: palette.toggle()
    }
    Shortcut {
        sequence: appBridge.shortcutMap.inspect
        enabled: window.shortcutsLive
        onActivated: window.runAction("inspect")
    }
    Shortcut {
        sequence: appBridge.shortcutMap.download
        enabled: window.shortcutsLive
        onActivated: window.runAction("download")
    }
    Shortcut {
        sequence: appBridge.shortcutMap.download_subtitle
        enabled: window.shortcutsLive
        onActivated: window.runAction("download_subtitle")
    }
    Shortcut {
        sequence: appBridge.shortcutMap.cancel
        enabled: window.shortcutsLive
        onActivated: window.runAction("cancel")
    }
    Shortcut {
        sequence: appBridge.shortcutMap.open_folder
        enabled: window.shortcutsLive
        onActivated: window.runAction("open_folder")
    }
    Shortcut {
        sequence: appBridge.shortcutMap.open_last
        enabled: window.shortcutsLive
        onActivated: window.runAction("open_last")
    }

    // ``.app{grid-template-columns:64px 1fr;grid-template-rows:48px 1fr 30px}``
    // with ``.rail{grid-row:1/4}``: the rail runs the full height and the bar
    // and the status line occupy only the content column, so neither hairline
    // crosses the rail.
    RowLayout {
        anchors.fill: parent
        spacing: 0

        IconRail {
            Layout.fillHeight: true
            currentIndex: window.currentPage
            onNavigate: function (index) { window.goTo(index) }
            onOpenPalette: palette.open()
        }

        ColumnLayout {
            Layout.fillWidth: true
            Layout.fillHeight: true
            spacing: 0

            CommandBar {
                Layout.fillWidth: true
                headline: appBridge.hasInfo ? appBridge.videoTitle : ""
                onOpenPalette: palette.open()
            }

            // The stack keeps every page alive; the wrapper only animates the
            // reveal so navigation reads as a transition, not a repaint.
            Item {
                id: pageFrame
                Layout.fillWidth: true
                Layout.fillHeight: true

                StackLayout {
                    id: stack
                    anchors.fill: parent
                    currentIndex: window.currentPage

                    DownloadPage {}
                    LibraryPage {}
                    SettingsPage {}
                }
            }

            StatusBar {
                Layout.fillWidth: true
                onLogRequested: window.openLog()
                onDownloadRequested: window.goTo(0)
            }
        }
    }

    CommandPalette {
        id: palette
        anchors.fill: parent
        onNavigateRequested: function (index) { window.goTo(index) }
        onActionRequested: function (action) { window.runAction(action) }
    }

    LogDialog {
        id: logDialog
        anchors.fill: parent
    }

    // The single chord grabber for shortcut recording. It only exists while a
    // row is armed; everything it swallows belongs to the chord being built,
    // and Escape gives the keyboard back without saving.
    Item {
        id: keyCatcher
        objectName: "keyCatcher"
        anchors.fill: parent
        visible: window.capturingShortcuts
        enabled: visible
        activeFocusOnTab: false

        Keys.onPressed: function (event) {
            if (event.key === Qt.Key_Escape) {
                event.accepted = true
                window.finishCapturing()
                return
            }
            // A lone modifier is only half a chord; wait for the key that
            // rides with it.
            if (event.key === Qt.Key_Control || event.key === Qt.Key_Alt
                    || event.key === Qt.Key_Shift || event.key === Qt.Key_Meta) {
                event.accepted = true
                return
            }
            var parts = []
            if (event.modifiers & Qt.ControlModifier) parts.push("Ctrl")
            if (event.modifiers & Qt.AltModifier) parts.push("Alt")
            if (event.modifiers & Qt.ShiftModifier) parts.push("Shift")
            var name = ""
            if (event.key === Qt.Key_Space)
                name = "Space"
            else if (event.key === Qt.Key_Return || event.key === Qt.Key_Enter)
                name = "Return"
            else if (event.key === Qt.Key_Tab)
                name = "Tab"
            else if (event.text.length === 1 && event.text >= "!" && event.text <= "~")
                name = event.text.toUpperCase()
            if (parts.length === 0 || name === "") {
                window.captureMessage = "Shortcuts need Ctrl or Alt plus a key."
                event.accepted = true
                return
            }
            var error = appBridge.setShortcut(window.capturingAction,
                                              parts.join("+") + "+" + name)
            if (error === "")
                window.finishCapturing()
            else
                window.captureMessage = error
            event.accepted = true
        }
    }

    // The bridge asks for a page when a command has to leave the current one —
    // "Redownload" hands the URL to the Download screen, for instance.
    Connections {
        target: appBridge
        function onRequestTab(index) { window.goTo(index) }
    }

    // Page switch: the new page fades in over 160 ms. Reduced motion keeps the
    // switch instant, and navigating to the same page never animates.
    Connections {
        target: window
        function onCurrentPageChanged() {
            pageFrame.opacity = 0
            pageReveal.restart()
        }
    }

    NumberAnimation {
        id: pageReveal
        target: pageFrame
        property: "opacity"
        to: 1
        duration: Theme.reducedMotion ? 0 : 160
        easing.type: Easing.OutCubic
    }

    onClosing: appBridge.saveWindowState(x + "," + y + "," + width + "," + height)

    Component.onCompleted: {
        // A URL handed in on the command line is inspected straight away.
        if (appBridge.url !== "" && !appBridge.hasInfo)
            appBridge.inspect()
    }
}
