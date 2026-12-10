import QtQuick
import QtQuick.Controls
import QtQuick.Layouts
import ".."

// 30px footer: the live status line on the left, the log's counts in the
// middle, readiness on the right. The counts are buttons — the only way to read
// what actually went wrong is the log itself.
Rectangle {
    id: root

    implicitHeight: Theme.statusbarHeight
    color: Theme.surface

    signal logRequested()
    signal downloadRequested()

    // A queue is only on the Download page, so the footer carries the fact
    // that work is happening wherever the user is. It is a door back there.
    readonly property string queueText: {
        if (appBridge.queueCount === 0)
            return ""
        var parts = []
        if (appBridge.downloadRunning)
            parts.push("downloading")
        if (appBridge.pendingCount > 0)
            parts.push(appBridge.pendingCount + " waiting")
        if (parts.length === 0)
            parts.push(appBridge.queueCount
                       + (appBridge.queueCount === 1 ? " job" : " jobs"))
        return "Queue · " + parts.join(" · ")
    }

    readonly property color stateColor: {
        if (appBridge.statusState === "failed") return Theme.error
        if (appBridge.statusState === "running") return Theme.info
        if (appBridge.statusState === "done") return Theme.success
        if (appBridge.statusState === "cancelled") return Theme.warning
        return Theme.textMuted
    }

    Rectangle {
        anchors.top: parent.top
        width: parent.width
        height: 1
        color: Theme.border
    }

    RowLayout {
        anchors.fill: parent
        anchors.leftMargin: Theme.lg
        anchors.rightMargin: Theme.lg
        spacing: Theme.sm

        Rectangle {
            implicitWidth: 7
            implicitHeight: 7
            radius: 999
            color: root.stateColor
        }

        Label {
            objectName: "chrome.statusMessage"
            Layout.fillWidth: true
            Layout.minimumWidth: 0
            text: appBridge.statusMessage
            // `.stat{color:var(--mu)}` — the whole footer is the muted caption
            // colour; only the status dot and the two counts depart from it.
            color: Theme.textMuted
            font.pixelSize: Theme.fontSmall
            elide: Text.ElideRight
        }

        AppButton {
            objectName: "chrome.queueIndicator"
            visible: root.queueText !== ""
            variant: "ghost"
            small: true
            iconName: "list"
            text: root.queueText
            tooltip: "Open the download queue"
            onClicked: root.downloadRequested()
        }

        AppButton {
            objectName: "chrome.logErrors"
            visible: appBridge.logErrorCount > 0
            variant: "ghost"
            small: true
            tone: "err"
            text: appBridge.logErrorCount + (appBridge.logErrorCount === 1 ? " error" : " errors")
            onClicked: root.logRequested()
        }

        AppButton {
            objectName: "chrome.logWarnings"
            visible: appBridge.logWarnCount > 0
            variant: "ghost"
            small: true
            tone: "warn"
            text: appBridge.logWarnCount + (appBridge.logWarnCount === 1 ? " warning" : " warnings")
            onClicked: root.logRequested()
        }

        Label {
            text: "Ready " + appBridge.readinessReadyCount + "/" + appBridge.readinessRows.length
            color: Theme.textMuted
            font.pixelSize: Theme.fontSmall
        }
    }
}
