import QtQuick
import QtQuick.Controls
import QtQuick.Layouts
import QtQuick.Dialogs
import ".."
import "../components"

// The one screen that matters: paste a URL, inspect, pick the exact stream in
// the matrix, choose a subtitle track, save. The flow sits beside the queue:
// the inspected video's card carries its own job summary and action, and the
// right-hand pane is the batch, visible without scrolling past the form.
Item {
    id: page

    objectName: "downloadPage"

    readonly property bool inspected: appBridge.hasInfo

    // Step 2 reads "done" once a *usable* pair is selected - the same fact the
    // Download button keys on, so the step can never claim more than the card
    // will act on.
    readonly property bool hasFormat: !!appBridge.selectedOption.format_selector

    readonly property string step1State: inspected ? "done" : "cur"
    readonly property string step2State: !inspected ? "lock" : (hasFormat ? "done" : "cur")
    readonly property string step3State: inspected ? "" : "lock"
    readonly property string step4State: inspected ? "" : "lock"

    // The reference collapses ``.dl`` to one column under 1000px. Here the rail
    // and the page padding are already spent, so the test is whether the row
    // still leaves a usable matrix beside the queue.
    readonly property bool stacked: host.width < Theme.panelWidth + 480
    readonly property real rowWidth: Math.min(Theme.contentMaxWidth, host.width)
    readonly property real rowX: (host.width - rowWidth) / 2
    readonly property real panelW: stacked
        ? Math.min(Theme.panelWidth, rowWidth) : Theme.panelWidth
    readonly property real flowW: stacked
        ? rowWidth : Math.max(320, rowWidth - Theme.columnGap - panelW)
    // The queue pane's own height: the queue card when there is work, the
    // empty-state card otherwise. Only the stacked layout has to reserve it.
    readonly property real queueHeight: appBridge.queueCount > 0
        ? Math.min(host.height, queuePane.implicitHeight)
        : queueEmpty.implicitHeight
    readonly property real flowH: stacked
        ? Math.max(220, host.height - queueHeight - Theme.columnGap)
        : host.height

    FolderDialog {
        id: folderPicker
        title: "Choose where downloads are saved"
        onAccepted: appBridge.setDownloadDir(selectedFolder)
    }

    ColumnLayout {
        id: pageHeader
        anchors.left: parent.left
        anchors.right: parent.right
        anchors.top: parent.top
        anchors.leftMargin: Theme.pagePaddingH
        anchors.rightMargin: Theme.pagePaddingH
        anchors.topMargin: Theme.pagePaddingV
        spacing: Theme.xs

        Label {
            objectName: "download.pageTitle"
            text: "Download"
            color: Theme.text
            font.pixelSize: Theme.fontH1
            font.letterSpacing: Theme.h1Tracking
            font.bold: true
        }
    }

    Item {
        id: host
        anchors.left: parent.left
        anchors.right: parent.right
        anchors.top: pageHeader.bottom
        anchors.bottom: parent.bottom
        anchors.leftMargin: Theme.pagePaddingH
        anchors.rightMargin: Theme.pagePaddingH
        anchors.topMargin: 22
        anchors.bottomMargin: Theme.md

        ScrollView {
            id: scroller
            objectName: "download.flowScroller"
            x: page.rowX
            y: 0
            width: page.flowW
            height: page.flowH
            clip: true
            contentWidth: availableWidth
            // ``main{overflow:auto}`` reserves a gutter for the scrollbar; the
            // handle gets the same 12 px here instead of lying across the cards.
            rightPadding: ScrollBar.vertical.visible ? ScrollBar.vertical.width : 0
            // ``AppScrollBar`` replaces the Basic ScrollView's own bars, which
            // carry their geometry in QML rather than from C++: each bar has to
            // place itself, and the horizontal slot has to be taken over too or
            // the style's trough is left behind.
            ScrollBar.vertical: AppScrollBar {
                parent: scroller
                x: scroller.width - width
                y: scroller.topPadding
                height: scroller.availableHeight
            }
            ScrollBar.horizontal: AppScrollBar {
                parent: scroller
                x: scroller.leftPadding
                y: scroller.height - height
                width: scroller.availableWidth
            }

            ColumnLayout {
                width: scroller.availableWidth
                spacing: 0

                // =============================================== 1 SOURCE
                StepItem {
                    Layout.fillWidth: true
                    number: 1
                    title: "Source"
                    state: page.step1State

                    RowLayout {
                        Layout.fillWidth: true
                        spacing: Theme.sm

                        CompactTextField {
                            objectName: "download.urlField"
                            Layout.fillWidth: true
                            Layout.minimumWidth: 0
                            label: "Video URL"
                            placeholderText: "Paste a video URL"
                            text: appBridge.url
                            onTextEdited: appBridge.url = text
                            onAccepted: { appBridge.url = text; appBridge.inspect() }
                        }

                        AppButton {
                            objectName: "download.pasteButton"
                            text: "Paste"
                            // Bordered like its ``Clear`` neighbour: a ghost here
                            // is bare text with a click handler, which nothing
                            // announces as a button.
                            tooltip: "Take the URL from the clipboard"
                            enabled: !appBridge.infoLoading
                            // ``text`` is bound to the bridge, so assigning
                            // the bridge fills the field too. A paste is a
                            // whole address, so it inspects without waiting for
                            // the typing debounce.
                            onClicked: {
                                var t = appBridge.clipboardText()
                                if (t !== "") {
                                    appBridge.url = t
                                    appBridge.inspect()
                                }
                            }
                        }

                        AppButton {
                            objectName: "download.clearButton"
                            text: "Clear"
                            enabled: appBridge.url !== ""
                            onClicked: appBridge.clearSource()
                        }

                        AppButton {
                            objectName: "download.inspectButton"
                            // One control, two meanings: while a probe runs it
                            // is the way to stop that probe, not a dead label.
                            text: appBridge.infoLoading ? "Cancel" : "Inspect"
                            variant: appBridge.infoLoading ? "danger" : "primary"
                            tooltip: appBridge.infoLoading
                                ? "Stop inspecting this URL"
                                : "Read the formats and subtitle tracks"
                            enabled: appBridge.infoLoading || appBridge.url !== ""
                            onClicked: appBridge.infoLoading
                                ? appBridge.cancelInspection()
                                : appBridge.inspect()
                        }
                    }

                    Label {
                        objectName: "download.infoError"
                        Layout.fillWidth: true
                        Layout.minimumWidth: 0
                        visible: appBridge.infoError !== ""
                        text: appBridge.infoError
                        color: Theme.error
                        font.pixelSize: Theme.fontSmall
                        wrapMode: Text.WordWrap
                    }

                    // The skeleton holds the hero's geometry, so inspecting
                    // never shifts the steps below it. ``.hero`` frames it exactly
                    // as the finished card does; ``.thumb.sk`` shimmers in place of
                    // the glyph and the two bars are the title and channel lines.
                    Rectangle {
                        id: heroSkeleton
                        objectName: "download.heroSkeleton"
                        Layout.fillWidth: true
                        Layout.topMargin: 14
                        visible: appBridge.infoLoading
                        implicitHeight: skeletonRow.implicitHeight + 24
                        radius: Theme.radiusLg
                        color: Theme.surface
                        border.width: 1
                        border.color: Theme.border

                        // The text column's share of the box: everything the row
                        // leaves after the frame, the thumb and one gap.
                        readonly property real textWidth: Math.max(
                            0, width - 24 - Theme.heroThumbWidth - Theme.lg)

                        Accessible.role: Accessible.StaticText
                        Accessible.name: "Inspecting formats and subtitle tracks"

                        RowLayout {
                            id: skeletonRow
                            anchors.fill: parent
                            anchors.margins: 12
                            // `.hero{gap:16px}`
                            spacing: Theme.lg

                            SkeletonBar {
                                animating: appBridge.infoLoading
                                Layout.preferredWidth: Theme.heroThumbWidth
                                Layout.preferredHeight: Math.round(Theme.heroThumbWidth * 9 / 16)
                                Layout.alignment: Qt.AlignTop
                            }

                            ColumnLayout {
                                Layout.fillWidth: true
                                Layout.minimumWidth: 0
                                Layout.alignment: Qt.AlignTop
                                // `.sk{height:18px}` then `margin-top:10px`, `height:14px`
                                spacing: 10

                                SkeletonBar {
                                    animating: appBridge.infoLoading
                                    Layout.preferredWidth: Math.round(heroSkeleton.textWidth * 0.8)
                                    Layout.preferredHeight: 18
                                }
                                SkeletonBar {
                                    animating: appBridge.infoLoading
                                    Layout.preferredWidth: Math.round(heroSkeleton.textWidth * 0.4)
                                    Layout.preferredHeight: 14
                                }
                            }
                        }
                    }

                    // The identity and the job live in one card: the video,
                    // the three facts, progress, outcomes and the primary
                    // action. The queue keeps its own pane beside the flow.
                    VideoCard {
                        Layout.fillWidth: true
                        Layout.topMargin: 14
                    }
                }

                // ============================================ 1b PLAYLIST
                // A playlist URL inspects its first video as the representative
                // the numbered steps below act on; this substep is the bulk
                // path. It is a card of its own because a range of entries has
                // to be scrolled and ticked as a list, not read as a summary
                // line under the URL field.
                StepItem {
                    objectName: "download.playlistStep"
                    Layout.fillWidth: true
                    number: 1
                    badge: "1b"
                    title: "Playlist"
                    note: appBridge.playlistUploader
                    state: appBridge.isPlaylistMode ? "cur" : "lock"
                    visible: appBridge.isPlaylistMode

                    PlaylistCard {
                        Layout.fillWidth: true
                    }
                }

                // =============================================== 2 FORMAT
                StepItem {
                    Layout.fillWidth: true
                    number: 2
                    title: "Format"
                    state: page.step2State

                    // While inspecting the reference reserves the matrix with one
                    // 140px shimmer rather than rows it has not earned yet.
                    ColumnLayout {
                        Layout.fillWidth: true
                        visible: appBridge.infoLoading
                        spacing: 0

                        Accessible.role: Accessible.StaticText
                        Accessible.name: "Inspecting formats and subtitle tracks"

                        SkeletonBar {
                            animating: appBridge.infoLoading
                            Layout.fillWidth: true
                            Layout.preferredHeight: 140
                        }
                    }

                    FormatMatrix {
                        Layout.fillWidth: true
                        visible: page.inspected && !appBridge.infoLoading
                        onPicked: function (codec, resolution) {
                            appBridge.pickFormat(codec, resolution)
                        }
                    }
                }

                // ============================================ 3 SUBTITLE
                // Bulk playlist jobs skip subtitles (a flat enumeration has no
                // tracks to pick), so this step belongs to the single-video
                // form only. Save-to moves up to keep the numbers contiguous.
                StepItem {
                    objectName: "download.subtitleStep"
                    Layout.fillWidth: true
                    number: 3
                    title: "Subtitle"
                    state: page.step3State
                    visible: !appBridge.isPlaylistMode

                    SubtitleTrackPicker {
                        Layout.fillWidth: true
                        enabled: page.inspected
                    }

                    AppButton {
                        objectName: "download.subtitleOnlyButton"
                        text: "Fetch subtitle only"
                        small: true
                        visible: page.inspected
                        enabled: appBridge.selectedSubtitleTrack !== ""
                        onClicked: appBridge.downloadSubtitleOnly()
                    }
                }

                // ============================================= 4 SAVE TO
                StepItem {
                    objectName: "download.saveStep"
                    Layout.fillWidth: true
                    number: appBridge.isPlaylistMode ? 3 : 4
                    title: "Save to"
                    state: page.step4State
                    showConnector: false

                    RowLayout {
                        Layout.fillWidth: true
                        spacing: Theme.sm

                        Label {
                            objectName: "download.folderLabel"
                            Layout.fillWidth: true
                            Layout.minimumWidth: 0
                            text: appBridge.downloadDir
                            color: Theme.text
                            font.pixelSize: Theme.fontTiny
                            font.family: Theme.monoFont
                            elide: Text.ElideMiddle
                        }

                        AppButton {
                            text: "Change…"
                            small: true
                            onClicked: folderPicker.open()
                        }

                        AppButton {
                            text: "Open"
                            small: true
                            variant: "ghost"
                            onClicked: appBridge.openDownloadFolder()
                        }
                    }
                }

                // The queue is the page's right-hand pane, so the flow ends at
                // the last step instead of carrying a list the user has to
                // scroll to find.
                Item { Layout.preferredHeight: Theme.lg }
            }
        }

        // ------------------------------------------------------- queue pane
        // The batch is the one thing that has to stay visible while the form
        // is being filled in: every job added here appears beside the flow,
        // not below it.
        QueueList {
            id: queuePane
            x: page.stacked
               ? page.rowX + (page.rowWidth - page.panelW) / 2
               : page.rowX + page.flowW + Theme.columnGap
            y: page.stacked ? page.flowH + Theme.columnGap : 0
            width: page.panelW
            // The pane gets the page height, so a long batch scrolls inside
            // the card rather than running past the status bar.
            maxListHeight: Math.max(160, host.height - 150)
        }

        AppCard {
            id: queueEmpty
            objectName: "queue.emptyCard"
            visible: appBridge.queueCount === 0
            x: queuePane.x
            y: queuePane.y
            width: page.panelW
            title: "Queue"

            ColumnLayout {
                Layout.fillWidth: true
                Layout.topMargin: 2
                Layout.bottomMargin: 6
                spacing: 6

                Label {
                    Layout.fillWidth: true
                    Layout.minimumWidth: 0
                    text: "No jobs queued yet."
                    color: Theme.text
                    font.pixelSize: Theme.fontSmall
                    font.weight: Font.DemiBold
                    wrapMode: Text.WordWrap
                }

                Label {
                    Layout.fillWidth: true
                    Layout.minimumWidth: 0
                    text: "Inspect a video, then use Download or Add to queue. Jobs run one at a time and appear here."
                    color: Theme.textMuted
                    font.pixelSize: Theme.fontTiny
                    wrapMode: Text.WordWrap
                }
            }
        }
    }
}
