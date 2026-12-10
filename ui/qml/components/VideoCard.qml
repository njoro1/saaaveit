import QtQuick
import QtQuick.Controls
import QtQuick.Layouts
import ".."

// The inspected video and the job it will produce, in one card.
//
// Everything that describes the *job* - what will be fetched, how big, what to
// do next - lives here beside the video's identity, so the numbered steps stay
// about deciding and the primary action sits on the thing being acted on. Live
// progress and outcomes belong to the queue pane on the right, not this card.
Rectangle {
    id: root

    objectName: "download.heroCard"

    // The card only exists once there is a video to describe. Keeping the
    // binding here means the page can place it in its column unconditionally.
    // A playlist inspection also probes its first entry, but that video is
    // only the representative for the format grid; the playlist card owns the
    // job there, so this single-video card stays out of the way.
    visible: appBridge.hasInfo && !appBridge.infoLoading
             && !appBridge.isPlaylistMode
    opacity: visible ? 1 : 0
    implicitHeight: column.implicitHeight + 2 * Theme.md
    radius: Theme.radiusLg
    color: Theme.surface
    border.width: 1
    border.color: Theme.border

    Behavior on opacity {
        NumberAnimation {
            duration: Theme.reducedMotion ? 0 : 140
            easing.type: Easing.OutCubic
        }
    }

    property bool busy: appBridge.downloadRunning

    // The row the matrix says is pressed. ``formatRows`` carries the selection
    // flag, so this card cannot disagree with the grid beside it.
    readonly property var chosen: {
        var rows = appBridge.formatRows
        for (var i = 0; i < rows.length; i++) {
            if (rows[i].selected)
                return rows[i]
        }
        return null
    }

    readonly property string videoText: chosen === null
        ? "Not chosen"
        : (chosen.isBest ? "Best available" : chosen.codecLabel + " · " + chosen.resLabel)
    readonly property string subtitleText: appBridge.selectedSubtitleTrack === ""
        ? "None" : appBridge.selectedSubtitleLabel
    // The reference keeps the estimate honest: a specific stream reports its
    // filesize, "best" cannot be sized before the request is made, and a pair
    // that cannot be had reports nothing.
    readonly property string sizeText: chosen === null
        ? "—"
        : (chosen.isBest ? "Unknown until download" : chosen.sizeText)

    readonly property string whyNot: actionReady
        ? "" : (actionKind === "completed"
            ? "Already downloaded — pick another format to fetch it again."
            : (appBridge.hasInfo
                ? (appBridge.selectionError !== ""
                    ? appBridge.selectionError
                    : (appBridge.url === ""
                        ? "Paste a video URL first."
                        : "Choose a format to continue."))
                : "Inspect a video first."))

    // The one button means several things, and the bridge decides which: commit
    // a new job, join the batch already running, start a queue that came back
    // from the last session stopped, or say the work is already done.
    readonly property string actionKind: appBridge.primaryAction
    readonly property string actionText: actionKind === "queue"
        ? "Add to queue" : (actionKind === "start" ? "Start queue"
        : (actionKind === "completed" ? "Completed" : "Download"))
    readonly property bool actionReady: actionKind === "start"
        || (actionKind !== "completed" && appBridge.canDownload)

    // A queued job is silent unless something says otherwise: the form stays
    // editable so the user can add another, and the new row appears in the
    // queue pane. This confirmation names the commit where the action happened.
    property int lastQueueCount: 0
    property string queueFeedback: ""
    // "ok" for a commit, "warn" for a refused add (duplicate or full queue).
    property string queueFeedbackTone: "ok"

    function showQueueFeedback(message, tone) {
        root.queueFeedback = message
        root.queueFeedbackTone = tone
        feedbackTimer.restart()
    }

    onVisibleChanged: lastQueueCount = appBridge.queueCount

    Component.onCompleted: lastQueueCount = appBridge.queueCount

    Connections {
        target: appBridge
        function onQueueChanged() {
            var count = appBridge.queueCount
            if (count > root.lastQueueCount && root.visible) {
                var added = count - root.lastQueueCount
                root.showQueueFeedback(added === 1
                    ? "Added to queue"
                    : "Added " + added + " videos to the queue", "ok")
            }
            root.lastQueueCount = count
        }

        // A refused add changes nothing in the list, so its reason has to come
        // back as an event rather than as a count the card can compare.
        function onQueueRejected(message) {
            if (root.visible)
                root.showQueueFeedback(message, "warn")
        }
    }

    Timer {
        id: feedbackTimer
        interval: 2600
        onTriggered: root.queueFeedback = ""
    }

    ColumnLayout {
        id: column
        anchors.left: parent.left
        anchors.right: parent.right
        anchors.top: parent.top
        anchors.margins: Theme.md
        spacing: Theme.md

        // ---------------------------------------------------------- identity
        RowLayout {
            id: heroRow
            Layout.fillWidth: true
            spacing: Theme.lg

            MediaThumb {
                objectName: "download.mediaThumb"
                Layout.preferredWidth: Theme.heroThumbWidth
                Layout.alignment: Qt.AlignTop
                source: appBridge.videoThumbnail
                duration: appBridge.videoDuration
            }

            ColumnLayout {
                Layout.fillWidth: true
                Layout.minimumWidth: 0
                Layout.alignment: Qt.AlignTop
                spacing: 2

                Label {
                    objectName: "download.heroTitle"
                    Layout.fillWidth: true
                    text: appBridge.videoTitle
                    color: Theme.text
                    font.pixelSize: Theme.heroTitleSize
                    font.weight: Font.DemiBold
                    wrapMode: Text.WordWrap
                    lineHeight: 1.3
                }

                Label {
                    objectName: "download.heroChannel"
                    Layout.fillWidth: true
                    Layout.minimumWidth: 0
                    visible: appBridge.videoChannel !== ""
                    text: appBridge.videoChannel
                    color: Theme.textMuted
                    font.pixelSize: Theme.fontSmall
                    elide: Text.ElideRight
                }

                Flow {
                    Layout.fillWidth: true
                    // `.chips{margin-top:10px;gap:6px}`
                    Layout.topMargin: 10
                    spacing: 6

                    Chip {
                        text: appBridge.sourceLanguage !== ""
                              ? appBridge.sourceLanguage.toUpperCase() + " audio"
                              : "language unknown"
                    }

                    Chip {
                        objectName: "download.heroIdChip"
                        visible: appBridge.videoId !== ""
                        clickable: true
                        mono: true
                        iconName: "copy"
                        text: "ID " + appBridge.videoId
                        onClicked: appBridge.copyVideoId()

                        Accessible.name: "Copy video ID " + appBridge.videoId
                    }

                    Chip {
                        visible: appBridge.hasAv1
                        text: "AV1"
                        tone: appBridge.selectedCodec === "av1" ? "acc" : ""
                    }
                    Chip {
                        visible: appBridge.hasVp9
                        text: "VP9"
                        tone: appBridge.selectedCodec === "vp9" ? "acc" : ""
                    }
                    Chip {
                        visible: appBridge.hasH264
                        text: "H.264"
                        tone: appBridge.selectedCodec === "h264" ? "acc" : ""
                    }
                }
            }
        }

        Rectangle {
            Layout.fillWidth: true
            Layout.preferredHeight: 1
            color: Theme.border
        }

        // ------------------------------------- the three facts it was built from
        // Compact cells rather than the old vertical panel: this card shares
        // its width with the video identity, so the facts read as one line.
        RowLayout {
            id: factsRow
            Layout.fillWidth: true
            spacing: Theme.lg

            ColumnLayout {
                Layout.fillWidth: true
                Layout.minimumWidth: 0
                spacing: 2

                Label {
                    text: "Video"
                    color: Theme.textMuted
                    font.pixelSize: Theme.fontTiny
                }

                Label {
                    objectName: "download.summaryVideo"
                    Layout.fillWidth: true
                    Layout.minimumWidth: 0
                    text: root.videoText
                    color: Theme.text
                    font.pixelSize: Theme.fontSmall
                    font.weight: Font.Medium
                    elide: Text.ElideRight
                }
            }

            ColumnLayout {
                Layout.fillWidth: true
                Layout.minimumWidth: 0
                spacing: 2

                Label {
                    text: "Subtitle"
                    color: Theme.textMuted
                    font.pixelSize: Theme.fontTiny
                }

                Label {
                    objectName: "download.summarySubtitle"
                    Layout.fillWidth: true
                    Layout.minimumWidth: 0
                    text: root.subtitleText
                    color: Theme.text
                    font.pixelSize: Theme.fontSmall
                    font.weight: Font.Medium
                    elide: Text.ElideRight
                }
            }

            ColumnLayout {
                Layout.fillWidth: true
                Layout.minimumWidth: 0
                spacing: 2

                Label {
                    text: "Size"
                    color: Theme.textMuted
                    font.pixelSize: Theme.fontTiny
                }

                Label {
                    objectName: "download.summarySize"
                    Layout.fillWidth: true
                    Layout.minimumWidth: 0
                    text: root.sizeText
                    color: Theme.text
                    font.pixelSize: Theme.fontTiny
                    font.family: Theme.monoFont
                    elide: Text.ElideRight
                }
            }
        }

        AppButton {
            objectName: "download.openFolderButton"
            visible: appBridge.downloadedVideo !== ""
                     || appBridge.downloadedSubtitle !== ""
            text: "Open video folder"
            small: true
            onClicked: appBridge.openDownloadFolder()
        }

        Label {
            objectName: "download.notice"
            Layout.fillWidth: true
            Layout.minimumWidth: 0
            visible: appBridge.downloadNotice !== ""
            text: appBridge.downloadNotice
            color: Theme.warning
            font.pixelSize: Theme.fontSmall
            wrapMode: Text.WordWrap
        }

        // ``.ban`` sits between the notice and the buttons: the explanation
        // outlives the failed run on purpose, so a user who tabs back later
        // still finds the reason - and the doors - right where the failure
        // happened rather than under the actions.
        FailureBanner {
            Layout.fillWidth: true
            Layout.preferredHeight: implicitHeight
            visible: appBridge.failureActive
        }

        // ---------------------------------------------------------- the action
        Item {
            id: actionZone
            Layout.fillWidth: true
            Layout.topMargin: 2
            Layout.preferredHeight: actionRow.implicitHeight

            RowLayout {
                id: actionRow
                anchors.fill: parent
                spacing: 8

                AppButton {
                    objectName: "download.downloadButton"
                    Layout.fillWidth: true
                    Layout.preferredHeight: Theme.primaryActionHeight
                    text: root.actionText
                    // The same primary treatment as the rest of the app: the
                    // theme accent is the fill, so this reads as the one action
                    // of the card rather than a stray control.
                    variant: "primary"
                    iconName: root.actionKind === "queue" ? "plus"
                            : (root.actionKind === "completed" ? "check" : "download")
                    enabled: root.actionReady
                    onClicked: appBridge.runPrimaryAction()
                }

                AppButton {
                    objectName: "download.cancelButton"
                    Layout.preferredHeight: Theme.primaryActionHeight
                    visible: root.busy
                    text: "Cancel"
                    variant: "danger"
                    onClicked: appBridge.cancelDownload()
                }
            }

            // A commit is confirmed where it happened; the row itself appears in
            // the queue pane, but that is peripheral when the eye is on the form.
            // It is an overlay so confirmation never grows or shifts the card.
            Rectangle {
                id: queueToast
                objectName: "download.queueToast"
                anchors.left: parent.left
                anchors.right: parent.right
                anchors.bottom: parent.top
                anchors.bottomMargin: 6
                height: implicitHeight
                implicitHeight: toastRow.implicitHeight + 12
                z: 5
                radius: Theme.radiusMd
                // The reference tint is 11-13% of the hue, built for an inline
                // wash over the card where nothing sits behind it. Floating
                // above the legs section, that wash is invisible — the same
                // text shows straight through the toast, so the leg label and
                // the toast read as one garbled line. Blend the hue over the
                // card surface instead: the tint still carries the colour, the
                // toast no longer lets anything through.
                color: Qt.tint(Theme.surface,
                               root.queueFeedbackTone === "warn"
                               ? Theme.warningTint : Theme.successTint)
                border.width: 1
                border.color: root.queueFeedbackTone === "warn"
                    ? Theme.warning : Theme.success

                visible: root.queueFeedback !== "" || opacity > 0.01
                opacity: root.queueFeedback !== "" ? 1 : 0
                Behavior on opacity {
                    NumberAnimation { duration: Theme.reducedMotion ? 0 : 140 }
                }

                RowLayout {
                    id: toastRow
                    anchors.fill: parent
                    anchors.leftMargin: Theme.sm
                    anchors.rightMargin: Theme.sm
                    spacing: Theme.sm

                    StatusMark {
                        status: root.queueFeedbackTone === "warn" ? "todo" : "ok"
                        text: ""
                    }

                    Label {
                        objectName: "download.queueToastText"
                        Layout.fillWidth: true
                        Layout.minimumWidth: 0
                        text: root.queueFeedback
                        color: Theme.text
                        font.pixelSize: Theme.fontSmall
                        elide: Text.ElideRight

                        Accessible.role: Accessible.StaticText
                        Accessible.name: text
                    }
                }
            }
        }

        // One warning area: the action-readiness sentence and the readiness
        // checklist reason describe the same blocked state, so only the more
        // specific one is shown at a time rather than stacking two lines.
        RowLayout {
            Layout.fillWidth: true
            spacing: 0

            Label {
                objectName: "download.whyNot"
                visible: root.whyNot !== "" && appBridge.blockedReason === ""
                text: root.whyNot
                color: Theme.warning
                font.pixelSize: Theme.fontSmall
                Layout.fillWidth: true
                Layout.minimumWidth: 0
                wrapMode: Text.WordWrap
            }

            // The reason is derived from the readiness list and can be long.
            // A Layout sizes a non-filling item to its full implicit width and
            // lets it overflow the row, so this one fills and elides instead.
            Label {
                objectName: "download.blockedReason"
                visible: appBridge.blockedReason !== ""
                text: appBridge.blockedReason
                color: Theme.warning
                font.pixelSize: Theme.fontSmall
                elide: Text.ElideRight
                Layout.fillWidth: true
                Layout.minimumWidth: 0
                Layout.maximumWidth: 420
            }
        }
    }
}
