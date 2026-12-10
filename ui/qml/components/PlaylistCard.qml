import QtQuick
import QtQuick.Controls
import QtQuick.Layouts
import ".."

// The bulk path for a playlist inspection: range in, ticks adjusted, every tick
// becomes its own job.
//
// This is a card, not a strip: a playlist can hold dozens of entries, so the
// list gets a real box to scroll in (a Layout sizes from `implicitHeight`, and
// a bare ListView has none — which is why the old inline list collapsed to a
// single row). The page owns the card and places it in its own substep.
AppCard {
    id: root

    objectName: "download.playlistCard"
    visible: appBridge.isPlaylistMode
    opacity: visible ? 1 : 0
    title: "Playlist"
    note: appBridge.playlistTitle
    paddingV: 10
    bodySpacing: Theme.sm

    Behavior on opacity {
        NumberAnimation {
            duration: Theme.reducedMotion ? 0 : 140
            easing.type: Easing.OutCubic
        }
    }

    readonly property int rowHeight: Theme.comfortable ? 42 : 38
    // Enough rows to work in without turning the page into the list: the card
    // shows every entry of a short playlist and scrolls the rest in its own
    // body. The bar stays visible exactly when the rows overflow.
    readonly property int listHeight: Math.min(
        520, Math.max(200, appBridge.playlistCount * rowHeight))

    headerExtra: [
        Label {
            objectName: "download.playlistTitle"
            text: appBridge.playlistCount + " videos"
            color: Theme.textMuted
            font.pixelSize: Theme.fontSmall
            elide: Text.ElideRight
        },

        Chip {
            objectName: "playlist.selectedChip"
            text: appBridge.playlistSelectedCount + " selected"
            tone: appBridge.playlistSelectedCount > 0 ? "acc" : ""
        }
    ]

    ColumnLayout {
        Layout.fillWidth: true
        spacing: Theme.sm

        RowLayout {
            Layout.fillWidth: true
            spacing: Theme.sm

            CompactTextField {
                id: playlistRange
                objectName: "playlist.rangeField"
                Layout.fillWidth: true
                Layout.minimumWidth: 0
                label: "Range"
                placeholderText: "1-10,15 or all"
                onAccepted: appBridge.applyPlaylistRange(text)
            }

            AppButton {
                objectName: "playlist.applyRangeButton"
                text: "Select"
                // The same affordance rule as the URL row's ``Paste``: a
                // full-size labelled action beside a field has to look
                // pressable.
                onClicked: appBridge.applyPlaylistRange(playlistRange.text)
            }
        }

        ListView {
            id: playlistList
            objectName: "playlist.list"
            // A Layout sizes this item; an explicit `height` is ignored by the
            // parent ColumnLayout. That is what pinned the old list to one 36px
            // row and made its scrollbar unreachable.
            Layout.fillWidth: true
            Layout.preferredHeight: root.listHeight
            Layout.minimumHeight: 0
            clip: true
            model: appBridge.playlistRows
            boundsBehavior: Flickable.StopAtBounds
            interactive: contentHeight > height

            // Like the queue: the Flickable places its own bar. Do not re-parent
            // it — the attached bar's geometry comes from the flickable.
            ScrollBar.vertical: AppScrollBar {
                policy: playlistList.interactive
                        ? ScrollBar.AlwaysOn : ScrollBar.AlwaysOff
            }

            // Keep the wheel inside this box. The page is one big ScrollView,
            // and its wheel handling otherwise runs alongside the list's: a
            // notch over the playlist scrolled both, so the page moved while
            // the rows moved. `blocking` stops the event from reaching the
            // page's flickable, and the handler moves the rows itself — a bare
            // blocking handler would swallow the wheel without scrolling.
            WheelHandler {
                // A short list has nothing to scroll: let the page keep the
                // wheel there instead of trapping it over a card with no
                // overflow.
                enabled: playlistList.contentHeight > playlistList.height
                blocking: true
                onWheel: function (event) {
                    var maxY = Math.max(
                        0, playlistList.contentHeight - playlistList.height)
                    // A wheel notch reports angles; a touchpad reports pixels.
                    var step = event.pixelDelta.y !== 0
                             ? event.pixelDelta.y : event.angleDelta.y / 2
                    playlistList.contentY = Math.max(
                        0, Math.min(maxY, playlistList.contentY - step))
                }
            }

            delegate: ItemDelegate {
                id: playlistRow
                objectName: "playlist.row"
                width: playlistList.width
                height: root.rowHeight
                padding: 0
                // The whole row is a hit target, not just the little box: a
                // playlist is ticked with the pointer moving down a column of
                // titles, and threading every click through the checkbox is
                // needless precision.
                onClicked: appBridge.setPlaylistChecked(
                    modelData.index, !modelData.checked)
                background: Rectangle {
                    color: playlistRow.hovered ? Theme.surfaceAlt : "transparent"
                }

                RowLayout {
                    anchors.fill: parent
                    anchors.leftMargin: 4
                    anchors.rightMargin: 8
                    spacing: Theme.sm

                    CheckBox {
                        objectName: "playlist.rowCheck"
                        checked: modelData.checked
                        Accessible.name: modelData.title
                        // The delegate handles a click anywhere else on the
                        // row; the box only reports its own toggle.
                        onToggled: appBridge.setPlaylistChecked(
                            modelData.index, checked)
                    }

                    Label {
                        Layout.fillWidth: true
                        Layout.minimumWidth: 0
                        text: (modelData.index + 1) + ". " + modelData.title
                        color: Theme.text
                        font.pixelSize: Theme.fontSmall
                        elide: Text.ElideRight
                    }

                    Label {
                        visible: modelData.durationText !== ""
                        text: modelData.durationText
                        color: Theme.textMuted
                        font.pixelSize: Theme.fontTiny
                        font.family: Theme.monoFont
                    }
                }
            }
        }

        Label {
            Layout.fillWidth: true
            Layout.minimumWidth: 0
            text: "Every ticked video becomes its own job, at the format picked "
                + "below. Subtitle tracks are skipped in a batch."
            color: Theme.textMuted
            font.pixelSize: Theme.fontTiny
            wrapMode: Text.WordWrap
        }

        AppButton {
            objectName: "playlist.enqueueButton"
            Layout.alignment: Qt.AlignRight
            text: "Add " + appBridge.playlistSelectedCount + " to queue"
            variant: "primary"
            enabled: appBridge.playlistSelectedCount > 0
            onClicked: appBridge.downloadPlaylistSelection()
        }
    }
}
