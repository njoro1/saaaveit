import QtQuick
import QtQuick.Shapes

import "IconPaths.js" as IconPaths

// Stroke icon set, ported 1:1 from ``mockups/assets/icons.js``.
//
// Rendered with QtQuick.Shapes (no SVG image plugin needed, so the trimmed
// PyInstaller bundle cannot lose the icon set) on a 24x24 grid.
Item {
    id: root

    property string name: ""
    property color color: Theme.textMuted
    property real strokeWidth: 1.8

    implicitWidth: 16
    implicitHeight: 16

    readonly property real _scale: Math.min(width, height) / 24
    readonly property string _d: IconPaths.path(root.name)

    Shape {
        width: 24
        height: 24
        scale: root._scale
        transformOrigin: Item.TopLeft
        visible: root._d !== ""

        ShapePath {
            strokeColor: root.color
            strokeWidth: root.strokeWidth / Math.max(root._scale, 0.0001)
            fillColor: "transparent"
            capStyle: ShapePath.RoundCap
            joinStyle: ShapePath.RoundJoin
            PathSvg { path: root._d }
        }
    }
}
