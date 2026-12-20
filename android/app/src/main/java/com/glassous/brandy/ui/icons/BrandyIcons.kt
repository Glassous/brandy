package com.glassous.brandy.ui.icons

import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Brandy 统一自绘极简线性图标库（24×24，统一圆角端点与柔和比例）。
 */
object BrandyIcons {

    // region Navigation & Chrome

    val ArrowBack: ImageVector by lazy {
        brandyIcon("ArrowBack", autoMirror = true) {
            line(19f, 12f, 5.5f, 12f)
            stroke {
                moveTo(11f, 6.2f)
                lineTo(5.2f, 12f)
                lineTo(11f, 17.8f)
            }
        }
    }

    val ChevronRight: ImageVector by lazy {
        brandyIcon("ChevronRight", autoMirror = true) {
            stroke {
                moveTo(9.5f, 6.2f)
                lineTo(15.3f, 12f)
                lineTo(9.5f, 17.8f)
            }
        }
    }

    val ChevronLeft: ImageVector by lazy {
        brandyIcon("ChevronLeft", autoMirror = true) {
            stroke {
                moveTo(14.5f, 6.2f)
                lineTo(8.7f, 12f)
                lineTo(14.5f, 17.8f)
            }
        }
    }

    val ExpandMore: ImageVector by lazy {
        brandyIcon("ExpandMore") {
            stroke {
                moveTo(6.5f, 9.5f)
                lineTo(12f, 15f)
                lineTo(17.5f, 9.5f)
            }
        }
    }

    val Add: ImageVector by lazy {
        brandyIcon("Add") {
            line(12f, 5.5f, 12f, 18.5f)
            line(5.5f, 12f, 18.5f, 12f)
        }
    }

    val Backspace: ImageVector by lazy {
        brandyIcon("Backspace", autoMirror = true) {
            stroke {
                moveTo(9.2f, 6.2f)
                lineTo(18.6f, 6.2f)
                quadTo(20.6f, 6.2f, 20.6f, 8.2f)
                lineTo(20.6f, 15.8f)
                quadTo(20.6f, 17.8f, 18.6f, 17.8f)
                lineTo(9.2f, 17.8f)
                lineTo(3.6f, 12f)
                close()
            }
            line(11.8f, 9.6f, 16.4f, 14.4f)
            line(16.4f, 9.6f, 11.8f, 14.4f)
        }
    }

    val Close: ImageVector by lazy {
        brandyIcon("Close") {
            line(6.5f, 6.5f, 17.5f, 17.5f)
            line(17.5f, 6.5f, 6.5f, 17.5f)
        }
    }

    val Search: ImageVector by lazy {
        brandyIcon("Search") {
            circle(11f, 11f, 6.2f)
            line(15.6f, 15.6f, 19.6f, 19.6f)
        }
    }

    val MoreVert: ImageVector by lazy {
        brandyIcon("MoreVert") {
            dot(12f, 5.8f, 1.35f)
            dot(12f, 12f, 1.35f)
            dot(12f, 18.2f, 1.35f)
        }
    }

    val Refresh: ImageVector by lazy {
        brandyIcon("Refresh") {
            stroke {
                moveTo(19.2f, 11.2f)
                arcTo(7.2f, 7.2f, 0f, isMoreThanHalf = true, isPositiveArc = false, 17.8f, 16.4f)
            }
            stroke {
                moveTo(19.2f, 5.8f)
                lineTo(19.2f, 11.2f)
                lineTo(14.2f, 11.2f)
            }
        }
    }

    val Check: ImageVector by lazy {
        brandyIcon("Check") {
            stroke {
                moveTo(5.2f, 12.6f)
                lineTo(9.8f, 17.2f)
                lineTo(18.8f, 7.2f)
            }
        }
    }

    val CheckCircle: ImageVector by lazy {
        brandyIcon("CheckCircle") {
            circle(12f, 12f, 8.5f)
            stroke {
                moveTo(8.3f, 12.2f)
                lineTo(10.8f, 14.7f)
                lineTo(15.9f, 9.4f)
            }
        }
    }

    val ErrorOutline: ImageVector by lazy {
        brandyIcon("ErrorOutline") {
            circle(12f, 12f, 8.5f)
            line(12f, 7.8f, 12f, 12.6f)
            dot(12f, 16.1f, 1.05f)
        }
    }

    val Info: ImageVector by lazy {
        brandyIcon("Info") {
            circle(12f, 12f, 8.5f)
            line(12f, 11.2f, 12f, 16.2f)
            dot(12f, 8.1f, 1.05f)
        }
    }

    val OpenInNew: ImageVector by lazy {
        brandyIcon("OpenInNew", autoMirror = true) {
            stroke {
                moveTo(14.5f, 4.5f)
                lineTo(19.5f, 4.5f)
                lineTo(19.5f, 9.5f)
            }
            line(19.2f, 4.8f, 11f, 13f)
            stroke {
                moveTo(10.5f, 5.5f)
                lineTo(7f, 5.5f)
                quadTo(4.5f, 5.5f, 4.5f, 8f)
                lineTo(4.5f, 17f)
                quadTo(4.5f, 19.5f, 7f, 19.5f)
                lineTo(16f, 19.5f)
                quadTo(18.5f, 19.5f, 18.5f, 17f)
                lineTo(18.5f, 13.5f)
            }
        }
    }

    val NorthEast: ImageVector by lazy {
        brandyIcon("NorthEast") {
            line(7f, 17f, 17f, 7f)
            stroke {
                moveTo(9.5f, 7f)
                lineTo(17f, 7f)
                lineTo(17f, 14.5f)
            }
        }
    }

    val SouthWest: ImageVector by lazy {
        brandyIcon("SouthWest") {
            line(17f, 7f, 7f, 17f)
            stroke {
                moveTo(14.5f, 17f)
                lineTo(7f, 17f)
                lineTo(7f, 9.5f)
            }
        }
    }

    // endregion

    // region Core Tabs

    val Chat: ImageVector by lazy {
        brandyIcon("Chat") {
            stroke {
                moveTo(6.6f, 17.8f)
                lineTo(4.2f, 19.8f)
                curveTo(3.7f, 20.2f, 3.2f, 19.8f, 3.2f, 19.2f)
                lineTo(3.2f, 8.2f)
                quadTo(3.2f, 4.6f, 6.8f, 4.6f)
                lineTo(17.2f, 4.6f)
                quadTo(20.8f, 4.6f, 20.8f, 8.2f)
                lineTo(20.8f, 14.2f)
                quadTo(20.8f, 17.8f, 17.2f, 17.8f)
                close()
            }
            line(8.2f, 10f, 15.8f, 10f)
            line(8.2f, 13.3f, 13f, 13.3f)
        }
    }

    val Contacts: ImageVector by lazy {
        brandyIcon("Contacts") {
            circle(9.5f, 8.8f, 3.2f)
            stroke {
                moveTo(3.8f, 19f)
                curveTo(3.8f, 15.7f, 6.3f, 13.8f, 9.5f, 13.8f)
                curveTo(12.7f, 13.8f, 15.2f, 15.7f, 15.2f, 19f)
            }
            stroke {
                moveTo(15.6f, 6.5f)
                curveTo(17.2f, 6.8f, 18.2f, 8f, 18.2f, 9.4f)
                curveTo(18.2f, 10.8f, 17.2f, 11.9f, 15.6f, 12.2f)
            }
            stroke {
                moveTo(17.2f, 14.3f)
                curveTo(19f, 14.9f, 20.2f, 16.5f, 20.2f, 18.7f)
            }
        }
    }

    val Cloud: ImageVector by lazy {
        brandyIcon("Cloud") {
            stroke {
                moveTo(7.2f, 18.5f)
                lineTo(17.1f, 18.5f)
                curveTo(19.5f, 18.5f, 21.2f, 16.8f, 21.2f, 14.5f)
                curveTo(21.2f, 12.3f, 19.6f, 10.7f, 17.5f, 10.5f)
                curveTo(16.9f, 7.2f, 14.1f, 5.2f, 11.1f, 5.6f)
                curveTo(8.5f, 5.9f, 6.5f, 7.9f, 6.1f, 10.4f)
                curveTo(4.2f, 10.7f, 2.8f, 12.4f, 2.8f, 14.4f)
                curveTo(2.8f, 16.7f, 4.7f, 18.5f, 7.2f, 18.5f)
                close()
            }
        }
    }

    val Transfer: ImageVector by lazy {
        brandyIcon("Transfer") {
            line(4.5f, 8.6f, 19f, 8.6f)
            stroke {
                moveTo(15.2f, 5f)
                lineTo(19.2f, 8.6f)
                lineTo(15.2f, 12.2f)
            }
            line(19.5f, 15.6f, 5f, 15.6f)
            stroke {
                moveTo(8.8f, 12f)
                lineTo(4.8f, 15.6f)
                lineTo(8.8f, 19.2f)
            }
        }
    }

    val User: ImageVector by lazy {
        brandyIcon("User") {
            circle(12f, 8.5f, 3.6f)
            stroke {
                moveTo(5.2f, 19.2f)
                curveTo(5.6f, 15.6f, 8.3f, 14f, 12f, 14f)
                curveTo(15.7f, 14f, 18.4f, 15.6f, 18.8f, 19.2f)
            }
        }
    }

    // endregion

    // region Social, Group & Actions

    val UserAdd: ImageVector by lazy {
        brandyIcon("UserAdd") {
            circle(9.8f, 8.6f, 3.3f)
            stroke {
                moveTo(4f, 19f)
                curveTo(4.3f, 15.8f, 6.7f, 14f, 9.8f, 14f)
                curveTo(12.2f, 14f, 14.2f, 15f, 15.1f, 17f)
            }
            line(18.5f, 8.5f, 18.5f, 14.5f)
            line(15.5f, 11.5f, 21.5f, 11.5f)
        }
    }

    val UserRemove: ImageVector by lazy {
        brandyIcon("UserRemove") {
            circle(9.8f, 8.6f, 3.3f)
            stroke {
                moveTo(4f, 19f)
                curveTo(4.3f, 15.8f, 6.7f, 14f, 9.8f, 14f)
                curveTo(12.2f, 14f, 14.2f, 15f, 15.1f, 17f)
            }
            line(15.8f, 11.5f, 21.2f, 11.5f)
        }
    }

    val GroupAdd: ImageVector by lazy {
        brandyIcon("GroupAdd") {
            circle(9f, 8.8f, 3f)
            stroke {
                moveTo(3.5f, 18.8f)
                curveTo(3.8f, 15.8f, 6f, 14.2f, 9f, 14.2f)
                curveTo(12f, 14.2f, 14.2f, 15.8f, 14.5f, 18.8f)
            }
            stroke {
                moveTo(15f, 6.8f)
                curveTo(16.4f, 7f, 17.3f, 8f, 17.3f, 9.3f)
            }
            line(19f, 12.2f, 19f, 17.2f)
            line(16.5f, 14.7f, 21.5f, 14.7f)
        }
    }

    val ManageAccounts: ImageVector by lazy {
        brandyIcon("ManageAccounts") {
            stroke {
                moveTo(12f, 3.8f)
                lineTo(18.8f, 6.4f)
                lineTo(18.8f, 11.6f)
                curveTo(18.8f, 15.8f, 16f, 18.8f, 12f, 20.4f)
                curveTo(8f, 18.8f, 5.2f, 15.8f, 5.2f, 11.6f)
                lineTo(5.2f, 6.4f)
                close()
            }
            circle(12f, 10f, 2.1f)
            stroke {
                moveTo(8.8f, 15.4f)
                curveTo(9.4f, 13.7f, 10.6f, 13.1f, 12f, 13.1f)
                curveTo(13.4f, 13.1f, 14.6f, 13.7f, 15.2f, 15.4f)
            }
        }
    }

    val Bot: ImageVector by lazy {
        brandyIcon("Bot") {
            line(12f, 3.8f, 12f, 6.6f)
            dot(12f, 3.6f, 1.1f)
            roundRect(4.5f, 6.8f, 19.5f, 18.2f, 4.2f)
            dot(9.4f, 12.2f, 1.25f)
            dot(14.6f, 12.2f, 1.25f)
            line(9.5f, 15.3f, 14.5f, 15.3f)
        }
    }

    val Announcement: ImageVector by lazy {
        brandyIcon("Announcement") {
            stroke {
                moveTo(18.5f, 5.5f)
                lineTo(10.5f, 9f)
                lineTo(6f, 9f)
                quadTo(4f, 9f, 4f, 11f)
                lineTo(4f, 12.6f)
                quadTo(4f, 14.6f, 6f, 14.6f)
                lineTo(10.5f, 14.6f)
                lineTo(18.5f, 18.1f)
                close()
            }
            stroke {
                moveTo(7.2f, 14.6f)
                lineTo(8.5f, 19.2f)
                quadTo(9f, 20.2f, 10.1f, 19.8f)
                lineTo(11f, 19.4f)
                lineTo(10f, 14.6f)
            }
        }
    }

    val History: ImageVector by lazy {
        brandyIcon("History") {
            stroke {
                moveTo(4.2f, 12f)
                arcTo(7.8f, 7.8f, 0f, isMoreThanHalf = true, isPositiveArc = true, 6.5f, 17.5f)
            }
            stroke {
                moveTo(4.2f, 6.8f)
                lineTo(4.2f, 12f)
                lineTo(9f, 12f)
            }
            stroke {
                moveTo(12f, 8.2f)
                lineTo(12f, 12.4f)
                lineTo(15f, 14.2f)
            }
        }
    }

    val Pin: ImageVector by lazy {
        brandyIcon("Pin") {
            stroke {
                moveTo(9.2f, 4.2f)
                lineTo(14.8f, 4.2f)
                lineTo(14f, 9.8f)
                lineTo(17.5f, 13.4f)
                lineTo(6.5f, 13.4f)
                lineTo(10f, 9.8f)
                close()
            }
            line(12f, 13.6f, 12f, 20f)
        }
    }

    val BellOff: ImageVector by lazy {
        brandyIcon("BellOff") {
            stroke {
                moveTo(8.8f, 5.2f)
                curveTo(10.6f, 4f, 13.4f, 4f, 15.2f, 5.5f)
                curveTo(16.6f, 6.7f, 17.2f, 8.5f, 17.2f, 10.6f)
                lineTo(17.2f, 12.5f)
            }
            stroke {
                moveTo(6.8f, 10.6f)
                lineTo(6.8f, 13.2f)
                lineTo(4.8f, 16.5f)
                lineTo(16f, 16.5f)
            }
            stroke {
                moveTo(10.2f, 19.1f)
                curveTo(10.7f, 20f, 13.3f, 20f, 13.8f, 19.1f)
            }
            line(4.5f, 4.5f, 19.5f, 19.5f)
        }
    }

    val BellActive: ImageVector by lazy {
        brandyIcon("BellActive") {
            stroke {
                moveTo(6.5f, 10.5f)
                curveTo(6.5f, 6.8f, 8.9f, 4.5f, 12f, 4.5f)
                curveTo(15.1f, 4.5f, 17.5f, 6.8f, 17.5f, 10.5f)
                lineTo(17.5f, 13.6f)
                lineTo(19.4f, 16.6f)
                lineTo(4.6f, 16.6f)
                lineTo(6.5f, 13.6f)
                close()
            }
            stroke {
                moveTo(10.1f, 19.1f)
                curveTo(10.7f, 20.1f, 13.3f, 20.1f, 13.9f, 19.1f)
            }
            stroke {
                moveTo(4.4f, 6.2f)
                curveTo(3.4f, 7.6f, 3f, 9f, 3f, 10.6f)
            }
            stroke {
                moveTo(19.6f, 6.2f)
                curveTo(20.6f, 7.6f, 21f, 9f, 21f, 10.6f)
            }
        }
    }

    val Reply: ImageVector by lazy {
        brandyIcon("Reply", autoMirror = true) {
            stroke {
                moveTo(9.2f, 7f)
                lineTo(4.4f, 11.4f)
                lineTo(9.2f, 15.8f)
            }
            stroke {
                moveTo(4.8f, 11.4f)
                lineTo(13.8f, 11.4f)
                curveTo(17.4f, 11.4f, 19.6f, 13.6f, 19.6f, 17.4f)
            }
        }
    }

    val Send: ImageVector by lazy {
        brandyIcon("Send", autoMirror = true) {
            stroke {
                moveTo(20f, 4.5f)
                lineTo(3.6f, 10.6f)
                lineTo(10.5f, 13.2f)
                lineTo(13.4f, 20.1f)
                close()
            }
            line(20f, 4.5f, 10.5f, 13.2f)
        }
    }

    val Emoji: ImageVector by lazy {
        brandyIcon("Emoji") {
            circle(12f, 12f, 8.5f)
            dot(9.1f, 10.1f, 1.05f)
            dot(14.9f, 10.1f, 1.05f)
            stroke {
                moveTo(8.6f, 14.3f)
                curveTo(9.7f, 16f, 14.3f, 16f, 15.4f, 14.3f)
            }
        }
    }

    val Gamepad: ImageVector by lazy {
        brandyIcon("Gamepad") {
            stroke {
                moveTo(7.2f, 7.5f)
                lineTo(16.8f, 7.5f)
                curveTo(19.6f, 7.5f, 21f, 9.8f, 20.6f, 14.2f)
                curveTo(20.4f, 16.5f, 18.8f, 17.6f, 17.2f, 16.6f)
                lineTo(14.8f, 15f)
                lineTo(9.2f, 15f)
                lineTo(6.8f, 16.6f)
                curveTo(5.2f, 17.6f, 3.6f, 16.5f, 3.4f, 14.2f)
                curveTo(3f, 9.8f, 4.4f, 7.5f, 7.2f, 7.5f)
                close()
            }
            line(7.2f, 11.4f, 10.2f, 11.4f)
            line(8.7f, 9.9f, 8.7f, 12.9f)
            dot(15.2f, 10.5f, 0.95f)
            dot(16.9f, 12.2f, 0.95f)
        }
    }

    val Logout: ImageVector by lazy {
        brandyIcon("Logout", autoMirror = true) {
            stroke {
                moveTo(10f, 4.8f)
                lineTo(7f, 4.8f)
                quadTo(4.5f, 4.8f, 4.5f, 7.3f)
                lineTo(4.5f, 16.7f)
                quadTo(4.5f, 19.2f, 7f, 19.2f)
                lineTo(10f, 19.2f)
            }
            line(10f, 12f, 19.2f, 12f)
            stroke {
                moveTo(15.5f, 8.2f)
                lineTo(19.5f, 12f)
                lineTo(15.5f, 15.8f)
            }
        }
    }

    // endregion

    // region Files, Drive & Media

    val Folder: ImageVector by lazy {
        brandyIcon("Folder") {
            stroke {
                moveTo(3.5f, 7.2f)
                quadTo(3.5f, 5.2f, 5.5f, 5.2f)
                lineTo(9.2f, 5.2f)
                lineTo(11.4f, 7.6f)
                lineTo(18.5f, 7.6f)
                quadTo(20.5f, 7.6f, 20.5f, 9.6f)
                lineTo(20.5f, 16.8f)
                quadTo(20.5f, 18.8f, 18.5f, 18.8f)
                lineTo(5.5f, 18.8f)
                quadTo(3.5f, 18.8f, 3.5f, 16.8f)
                close()
            }
        }
    }

    val FolderFilled: ImageVector by lazy {
        brandyIcon("FolderFilled") {
            fill(alpha = 0.28f) {
                moveTo(3.5f, 7.2f)
                quadTo(3.5f, 5.2f, 5.5f, 5.2f)
                lineTo(9.2f, 5.2f)
                lineTo(11.4f, 7.6f)
                lineTo(18.5f, 7.6f)
                quadTo(20.5f, 7.6f, 20.5f, 9.6f)
                lineTo(20.5f, 16.8f)
                quadTo(20.5f, 18.8f, 18.5f, 18.8f)
                lineTo(5.5f, 18.8f)
                quadTo(3.5f, 18.8f, 3.5f, 16.8f)
                close()
            }
            stroke {
                moveTo(3.5f, 7.2f)
                quadTo(3.5f, 5.2f, 5.5f, 5.2f)
                lineTo(9.2f, 5.2f)
                lineTo(11.4f, 7.6f)
                lineTo(18.5f, 7.6f)
                quadTo(20.5f, 7.6f, 20.5f, 9.6f)
                lineTo(20.5f, 16.8f)
                quadTo(20.5f, 18.8f, 18.5f, 18.8f)
                lineTo(5.5f, 18.8f)
                quadTo(3.5f, 18.8f, 3.5f, 16.8f)
                close()
            }
            line(3.6f, 10.6f, 20.4f, 10.6f, width = 1.4f)
        }
    }

    val FolderAdd: ImageVector by lazy {
        brandyIcon("FolderAdd") {
            stroke {
                moveTo(3.5f, 7.2f)
                quadTo(3.5f, 5.2f, 5.5f, 5.2f)
                lineTo(9.2f, 5.2f)
                lineTo(11.4f, 7.6f)
                lineTo(18.5f, 7.6f)
                quadTo(20.5f, 7.6f, 20.5f, 9.6f)
                lineTo(20.5f, 16.8f)
                quadTo(20.5f, 18.8f, 18.5f, 18.8f)
                lineTo(5.5f, 18.8f)
                quadTo(3.5f, 18.8f, 3.5f, 16.8f)
                close()
            }
            line(12f, 10.8f, 12f, 15.8f)
            line(9.5f, 13.3f, 14.5f, 13.3f)
        }
    }

    val FolderCopy: ImageVector by lazy {
        brandyIcon("FolderCopy") {
            stroke {
                moveTo(6.5f, 7.2f)
                quadTo(6.5f, 5.4f, 8.3f, 5.4f)
                lineTo(11.2f, 5.4f)
                lineTo(13f, 7.2f)
                lineTo(18.6f, 7.2f)
                quadTo(20.4f, 7.2f, 20.4f, 9f)
                lineTo(20.4f, 14.4f)
                quadTo(20.4f, 16.2f, 18.6f, 16.2f)
                lineTo(8.3f, 16.2f)
                quadTo(6.5f, 16.2f, 6.5f, 14.4f)
                close()
            }
            stroke {
                moveTo(3.6f, 9.2f)
                lineTo(3.6f, 17f)
                quadTo(3.6f, 19f, 5.6f, 19f)
                lineTo(16.6f, 19f)
            }
        }
    }

    val FolderMove: ImageVector by lazy {
        brandyIcon("FolderMove", autoMirror = true) {
            stroke {
                moveTo(3.5f, 7.2f)
                quadTo(3.5f, 5.2f, 5.5f, 5.2f)
                lineTo(9.2f, 5.2f)
                lineTo(11.4f, 7.6f)
                lineTo(18.5f, 7.6f)
                quadTo(20.5f, 7.6f, 20.5f, 9.6f)
                lineTo(20.5f, 16.8f)
                quadTo(20.5f, 18.8f, 18.5f, 18.8f)
                lineTo(5.5f, 18.8f)
                quadTo(3.5f, 18.8f, 3.5f, 16.8f)
                close()
            }
            line(8.8f, 13.3f, 15.2f, 13.3f)
            stroke {
                moveTo(12.8f, 10.9f)
                lineTo(15.2f, 13.3f)
                lineTo(12.8f, 15.7f)
            }
        }
    }

    val File: ImageVector by lazy {
        brandyIcon("File") {
            stroke {
                moveTo(7.2f, 3.8f)
                lineTo(13.8f, 3.8f)
                lineTo(18.5f, 8.5f)
                lineTo(18.5f, 18.2f)
                quadTo(18.5f, 20.2f, 16.5f, 20.2f)
                lineTo(7.2f, 20.2f)
                quadTo(5.2f, 20.2f, 5.2f, 18.2f)
                lineTo(5.2f, 5.8f)
                quadTo(5.2f, 3.8f, 7.2f, 3.8f)
                close()
            }
            stroke {
                moveTo(13.6f, 4f)
                lineTo(13.6f, 8.8f)
                lineTo(18.4f, 8.8f)
            }
        }
    }

    val FileText: ImageVector by lazy {
        brandyIcon("FileText") {
            stroke {
                moveTo(7.2f, 3.8f)
                lineTo(13.8f, 3.8f)
                lineTo(18.5f, 8.5f)
                lineTo(18.5f, 18.2f)
                quadTo(18.5f, 20.2f, 16.5f, 20.2f)
                lineTo(7.2f, 20.2f)
                quadTo(5.2f, 20.2f, 5.2f, 18.2f)
                lineTo(5.2f, 5.8f)
                quadTo(5.2f, 3.8f, 7.2f, 3.8f)
                close()
            }
            stroke {
                moveTo(13.6f, 4f)
                lineTo(13.6f, 8.8f)
                lineTo(18.4f, 8.8f)
            }
            line(8.6f, 12.6f, 15.2f, 12.6f)
            line(8.6f, 15.8f, 13.4f, 15.8f)
        }
    }

    val Paperclip: ImageVector by lazy {
        brandyIcon("Paperclip") {
            stroke {
                moveTo(17.8f, 11.4f)
                lineTo(10.8f, 18.4f)
                curveTo(8.9f, 20.3f, 5.9f, 20.3f, 4.4f, 18.8f)
                curveTo(2.9f, 17.3f, 2.9f, 14.3f, 4.8f, 12.4f)
                lineTo(12.2f, 5f)
                curveTo(13.6f, 3.6f, 15.9f, 3.6f, 17.1f, 4.8f)
                curveTo(18.3f, 6f, 18.3f, 8.3f, 16.9f, 9.7f)
                lineTo(9.8f, 16.8f)
                curveTo(9f, 17.6f, 7.6f, 17.6f, 6.9f, 16.9f)
                curveTo(6.2f, 16.2f, 6.2f, 14.8f, 7f, 14f)
                lineTo(13.6f, 7.4f)
            }
        }
    }

    val Upload: ImageVector by lazy {
        brandyIcon("Upload") {
            line(12f, 15.2f, 12f, 5.2f)
            stroke {
                moveTo(7.8f, 9.4f)
                lineTo(12f, 5.2f)
                lineTo(16.2f, 9.4f)
            }
            stroke {
                moveTo(4.8f, 14.6f)
                lineTo(4.8f, 17.2f)
                quadTo(4.8f, 19.2f, 6.8f, 19.2f)
                lineTo(17.2f, 19.2f)
                quadTo(19.2f, 19.2f, 19.2f, 17.2f)
                lineTo(19.2f, 14.6f)
            }
        }
    }

    val CloudUpload: ImageVector by lazy {
        brandyIcon("CloudUpload") {
            stroke {
                moveTo(7.4f, 18f)
                lineTo(6.2f, 18f)
                curveTo(4.1f, 18f, 2.8f, 16.4f, 2.8f, 14.4f)
                curveTo(2.8f, 12.4f, 4.2f, 10.7f, 6.1f, 10.4f)
                curveTo(6.5f, 7.8f, 8.6f, 5.8f, 11.2f, 5.6f)
                curveTo(14.2f, 5.3f, 16.9f, 7.3f, 17.5f, 10.5f)
                curveTo(19.6f, 10.7f, 21.2f, 12.3f, 21.2f, 14.4f)
                curveTo(21.2f, 16.4f, 19.7f, 18f, 17.6f, 18f)
                lineTo(16.6f, 18f)
            }
            line(12f, 19.5f, 12f, 12f)
            stroke {
                moveTo(9.2f, 14.8f)
                lineTo(12f, 12f)
                lineTo(14.8f, 14.8f)
            }
        }
    }

    val Download: ImageVector by lazy {
        brandyIcon("Download") {
            line(12f, 4.8f, 12f, 14.8f)
            stroke {
                moveTo(7.8f, 10.6f)
                lineTo(12f, 14.8f)
                lineTo(16.2f, 10.6f)
            }
            stroke {
                moveTo(4.8f, 15.2f)
                lineTo(4.8f, 17.2f)
                quadTo(4.8f, 19.2f, 6.8f, 19.2f)
                lineTo(17.2f, 19.2f)
                quadTo(19.2f, 19.2f, 19.2f, 17.2f)
                lineTo(19.2f, 15.2f)
            }
        }
    }

    val CloudDownload: ImageVector by lazy {
        brandyIcon("CloudDownload") {
            stroke {
                moveTo(7.4f, 17.8f)
                lineTo(6.2f, 17.8f)
                curveTo(4.1f, 17.8f, 2.8f, 16.2f, 2.8f, 14.2f)
                curveTo(2.8f, 12.2f, 4.2f, 10.5f, 6.1f, 10.2f)
                curveTo(6.5f, 7.6f, 8.6f, 5.6f, 11.2f, 5.4f)
                curveTo(14.2f, 5.1f, 16.9f, 7.1f, 17.5f, 10.3f)
                curveTo(19.6f, 10.5f, 21.2f, 12.1f, 21.2f, 14.2f)
                curveTo(21.2f, 16.2f, 19.7f, 17.8f, 17.6f, 17.8f)
                lineTo(16.6f, 17.8f)
            }
            line(12f, 12f, 12f, 19.5f)
            stroke {
                moveTo(9.2f, 16.7f)
                lineTo(12f, 19.5f)
                lineTo(14.8f, 16.7f)
            }
        }
    }

    val Share: ImageVector by lazy {
        brandyIcon("Share") {
            circle(17.5f, 6.2f, 2.4f)
            circle(6.2f, 12f, 2.4f)
            circle(17.5f, 17.8f, 2.4f)
            line(8.4f, 10.9f, 15.3f, 7.3f)
            line(8.4f, 13.1f, 15.3f, 16.7f)
        }
    }

    val Copy: ImageVector by lazy {
        brandyIcon("Copy") {
            roundRect(8.4f, 8.4f, 19.2f, 19.2f, 2.8f)
            stroke {
                moveTo(15.6f, 8.2f)
                lineTo(15.6f, 6.8f)
                quadTo(15.6f, 4.8f, 13.6f, 4.8f)
                lineTo(6.8f, 4.8f)
                quadTo(4.8f, 4.8f, 4.8f, 6.8f)
                lineTo(4.8f, 13.6f)
                quadTo(4.8f, 15.6f, 6.8f, 15.6f)
                lineTo(8.2f, 15.6f)
            }
        }
    }

    val Edit: ImageVector by lazy {
        brandyIcon("Edit") {
            stroke {
                moveTo(4.8f, 19.2f)
                lineTo(5.6f, 15.2f)
                lineTo(15.5f, 5.3f)
                curveTo(16.3f, 4.5f, 17.6f, 4.5f, 18.4f, 5.3f)
                lineTo(18.7f, 5.6f)
                curveTo(19.5f, 6.4f, 19.5f, 7.7f, 18.7f, 8.5f)
                lineTo(8.8f, 18.4f)
                close()
            }
            line(13.6f, 7.2f, 16.8f, 10.4f)
        }
    }

    val Trash: ImageVector by lazy {
        brandyIcon("Trash") {
            line(4.5f, 7f, 19.5f, 7f)
            stroke {
                moveTo(9f, 7f)
                lineTo(9.4f, 5f)
                quadTo(9.6f, 4.1f, 10.6f, 4.1f)
                lineTo(13.4f, 4.1f)
                quadTo(14.4f, 4.1f, 14.6f, 5f)
                lineTo(15f, 7f)
            }
            stroke {
                moveTo(6.4f, 7.2f)
                lineTo(7.2f, 17.8f)
                quadTo(7.4f, 19.8f, 9.4f, 19.8f)
                lineTo(14.6f, 19.8f)
                quadTo(16.6f, 19.8f, 16.8f, 17.8f)
                lineTo(17.6f, 7.2f)
            }
            line(10.2f, 11f, 10.4f, 16f, width = 1.6f)
            line(13.8f, 11f, 13.6f, 16f, width = 1.6f)
        }
    }

    val Image: ImageVector by lazy {
        brandyIcon("Image") {
            roundRect(3.8f, 4.8f, 20.2f, 19.2f, 3.2f)
            dot(8.5f, 9.4f, 1.35f)
            stroke {
                moveTo(4.6f, 16.8f)
                lineTo(9.4f, 12.2f)
                lineTo(13.2f, 15.8f)
                lineTo(15.8f, 13.4f)
                lineTo(19.6f, 17.2f)
            }
        }
    }

    val BrokenImage: ImageVector by lazy {
        brandyIcon("BrokenImage") {
            roundRect(3.8f, 4.8f, 20.2f, 19.2f, 3.2f)
            line(4.8f, 19f, 19.2f, 5f)
            dot(8.5f, 9.4f, 1.2f)
        }
    }

    val Video: ImageVector by lazy {
        brandyIcon("Video") {
            roundRect(3.8f, 5.2f, 20.2f, 18.8f, 3.2f)
            stroke {
                moveTo(10.2f, 9.2f)
                lineTo(15.6f, 12f)
                lineTo(10.2f, 14.8f)
                close()
            }
        }
    }

    val PlayCircle: ImageVector by lazy {
        brandyIcon("PlayCircle") {
            circle(12f, 12f, 8.6f)
            stroke {
                moveTo(10.2f, 8.8f)
                lineTo(15.8f, 12f)
                lineTo(10.2f, 15.2f)
                close()
            }
        }
    }

    val Audio: ImageVector by lazy {
        brandyIcon("Audio") {
            stroke {
                moveTo(9.6f, 16.8f)
                lineTo(9.6f, 6.2f)
                lineTo(18f, 4.6f)
                lineTo(18f, 15f)
            }
            circle(7.4f, 17f, 2.3f)
            circle(15.8f, 15.2f, 2.3f)
        }
    }

    val Headphones: ImageVector by lazy {
        brandyIcon("Headphones") {
            stroke {
                moveTo(4.6f, 13.6f)
                lineTo(4.6f, 11.8f)
                curveTo(4.6f, 7.6f, 7.9f, 4.5f, 12f, 4.5f)
                curveTo(16.1f, 4.5f, 19.4f, 7.6f, 19.4f, 11.8f)
                lineTo(19.4f, 13.6f)
            }
            roundRect(3.8f, 12.6f, 7.6f, 18.8f, 2f)
            roundRect(16.4f, 12.6f, 20.2f, 18.8f, 2f)
        }
    }

    val Pdf: ImageVector by lazy {
        brandyIcon("Pdf") {
            stroke {
                moveTo(7.2f, 3.8f)
                lineTo(13.8f, 3.8f)
                lineTo(18.5f, 8.5f)
                lineTo(18.5f, 18.2f)
                quadTo(18.5f, 20.2f, 16.5f, 20.2f)
                lineTo(7.2f, 20.2f)
                quadTo(5.2f, 20.2f, 5.2f, 18.2f)
                lineTo(5.2f, 5.8f)
                quadTo(5.2f, 3.8f, 7.2f, 3.8f)
                close()
            }
            stroke {
                moveTo(13.6f, 4f)
                lineTo(13.6f, 8.8f)
                lineTo(18.4f, 8.8f)
            }
            stroke(width = 1.6f) {
                moveTo(8.5f, 16.5f)
                curveTo(10.8f, 14f, 12.8f, 11.2f, 12.2f, 10.6f)
                curveTo(11.6f, 10f, 11.8f, 13.4f, 15.2f, 15.4f)
            }
        }
    }

    val Play: ImageVector by lazy {
        brandyIcon("Play") {
            stroke {
                moveTo(7.5f, 5.8f)
                lineTo(18.2f, 12f)
                lineTo(7.5f, 18.2f)
                close()
            }
        }
    }

    val Pause: ImageVector by lazy {
        brandyIcon("Pause") {
            roundRect(6.5f, 5.2f, 10.2f, 18.8f, 1.4f, fillAlpha = 0.2f)
            roundRect(13.8f, 5.2f, 17.5f, 18.8f, 1.4f, fillAlpha = 0.2f)
        }
    }

    val GridView: ImageVector by lazy {
        brandyIcon("GridView") {
            roundRect(4.2f, 4.2f, 10.4f, 10.4f, 2.2f)
            roundRect(13.6f, 4.2f, 19.8f, 10.4f, 2.2f)
            roundRect(4.2f, 13.6f, 10.4f, 19.8f, 2.2f)
            roundRect(13.6f, 13.6f, 19.8f, 19.8f, 2.2f)
        }
    }

    val ListView: ImageVector by lazy {
        brandyIcon("ListView") {
            dot(5.4f, 7f, 1.15f)
            line(9f, 7f, 19.2f, 7f)
            dot(5.4f, 12f, 1.15f)
            line(9f, 12f, 19.2f, 12f)
            dot(5.4f, 17f, 1.15f)
            line(9f, 17f, 19.2f, 17f)
        }
    }

    val Inbox: ImageVector by lazy {
        brandyIcon("Inbox") {
            stroke {
                moveTo(5.6f, 5.2f)
                lineTo(18.4f, 5.2f)
                lineTo(20.2f, 13.2f)
                lineTo(20.2f, 17.2f)
                quadTo(20.2f, 19f, 18.4f, 19f)
                lineTo(5.6f, 19f)
                quadTo(3.8f, 19f, 3.8f, 17.2f)
                lineTo(3.8f, 13.2f)
                close()
            }
            stroke {
                moveTo(4f, 13.2f)
                lineTo(8.5f, 13.2f)
                lineTo(10f, 15.6f)
                lineTo(14f, 15.6f)
                lineTo(15.5f, 13.2f)
                lineTo(20f, 13.2f)
            }
        }
    }

    // endregion

    // region Devices, Settings & Security

    val Smartphone: ImageVector by lazy {
        brandyIcon("Smartphone") {
            roundRect(6.8f, 3.6f, 17.2f, 20.4f, 2.8f)
            line(10.2f, 17.4f, 13.8f, 17.4f)
        }
    }

    val Laptop: ImageVector by lazy {
        brandyIcon("Laptop") {
            roundRect(4.8f, 5.4f, 19.2f, 15.2f, 2f)
            line(2.8f, 18.4f, 21.2f, 18.4f)
        }
    }

    val Devices: ImageVector by lazy {
        brandyIcon("Devices") {
            stroke {
                moveTo(13.2f, 16.2f)
                lineTo(3.6f, 16.2f)
                lineTo(3.6f, 7.6f)
                quadTo(3.6f, 5.8f, 5.4f, 5.8f)
                lineTo(16.6f, 5.8f)
                quadTo(18.4f, 5.8f, 18.4f, 7.6f)
            }
            line(2.8f, 18.8f, 12.6f, 18.8f)
            roundRect(15.2f, 9.6f, 20.8f, 19.2f, 1.8f)
        }
    }

    val Globe: ImageVector by lazy {
        brandyIcon("Globe") {
            circle(12f, 12f, 8.4f)
            stroke {
                moveTo(12f, 3.6f)
                curveTo(14.8f, 6.2f, 14.8f, 17.8f, 12f, 20.4f)
                curveTo(9.2f, 17.8f, 9.2f, 6.2f, 12f, 3.6f)
            }
            line(4f, 12f, 20f, 12f)
        }
    }

    val Lock: ImageVector by lazy {
        brandyIcon("Lock") {
            roundRect(5.2f, 10.6f, 18.8f, 20f, 2.8f)
            stroke {
                moveTo(8.2f, 10.6f)
                lineTo(8.2f, 7.8f)
                curveTo(8.2f, 5.4f, 9.9f, 3.8f, 12f, 3.8f)
                curveTo(14.1f, 3.8f, 15.8f, 5.4f, 15.8f, 7.8f)
                lineTo(15.8f, 10.6f)
            }
            dot(12f, 15.2f, 1.1f)
        }
    }

    val Palette: ImageVector by lazy {
        brandyIcon("Palette") {
            stroke {
                moveTo(12f, 3.8f)
                curveTo(7.4f, 3.8f, 3.8f, 7.4f, 3.8f, 12f)
                curveTo(3.8f, 16.6f, 7.4f, 20.2f, 12f, 20.2f)
                curveTo(13.6f, 20.2f, 14.6f, 19.2f, 14.6f, 17.8f)
                curveTo(14.6f, 16.5f, 15.6f, 15.8f, 16.9f, 15.8f)
                lineTo(17.9f, 15.8f)
                curveTo(19.6f, 15.8f, 20.2f, 14.4f, 20.2f, 12.6f)
                curveTo(20.2f, 7.6f, 16.6f, 3.8f, 12f, 3.8f)
                close()
            }
            dot(8.5f, 11.4f, 1.05f)
            dot(10.8f, 7.8f, 1.05f)
            dot(15.1f, 8.6f, 1.05f)
        }
    }

    val Vip: ImageVector by lazy {
        brandyIcon("Vip") {
            stroke {
                moveTo(4.2f, 8.2f)
                lineTo(7.8f, 11.6f)
                lineTo(12f, 5.6f)
                lineTo(16.2f, 11.6f)
                lineTo(19.8f, 8.2f)
                lineTo(18.2f, 17.8f)
                lineTo(5.8f, 17.8f)
                close()
            }
        }
    }

    val Camera: ImageVector by lazy {
        brandyIcon("Camera") {
            stroke {
                moveTo(4f, 8.8f)
                quadTo(4f, 7f, 5.8f, 7f)
                lineTo(8f, 7f)
                lineTo(9.6f, 4.8f)
                lineTo(14.4f, 4.8f)
                lineTo(16f, 7f)
                lineTo(18.2f, 7f)
                quadTo(20f, 7f, 20f, 8.8f)
                lineTo(20f, 17.2f)
                quadTo(20f, 19f, 18.2f, 19f)
                lineTo(5.8f, 19f)
                quadTo(4f, 19f, 4f, 17.2f)
                close()
            }
            circle(12f, 13f, 3.2f)
        }
    }

    val Scan: ImageVector by lazy {
        brandyIcon("Scan") {
            stroke {
                moveTo(4.2f, 8.6f)
                lineTo(4.2f, 6.6f)
                quadTo(4.2f, 4.2f, 6.6f, 4.2f)
                lineTo(8.6f, 4.2f)
            }
            stroke {
                moveTo(15.4f, 4.2f)
                lineTo(17.4f, 4.2f)
                quadTo(19.8f, 4.2f, 19.8f, 6.6f)
                lineTo(19.8f, 8.6f)
            }
            stroke {
                moveTo(19.8f, 15.4f)
                lineTo(19.8f, 17.4f)
                quadTo(19.8f, 19.8f, 17.4f, 19.8f)
                lineTo(15.4f, 19.8f)
            }
            stroke {
                moveTo(8.6f, 19.8f)
                lineTo(6.6f, 19.8f)
                quadTo(4.2f, 19.8f, 4.2f, 17.4f)
                lineTo(4.2f, 15.4f)
            }
            line(6.8f, 12f, 17.2f, 12f)
        }
    }

    val FlashOn: ImageVector by lazy {
        brandyIcon("FlashOn") {
            stroke {
                moveTo(13.2f, 3.6f)
                lineTo(5.8f, 13.2f)
                lineTo(11.4f, 13.2f)
                lineTo(10.8f, 20.4f)
                lineTo(18.2f, 10.8f)
                lineTo(12.6f, 10.8f)
                close()
            }
        }
    }

    val FlashOff: ImageVector by lazy {
        brandyIcon("FlashOff") {
            stroke {
                moveTo(13.2f, 3.6f)
                lineTo(12.6f, 10.8f)
                lineTo(18.2f, 10.8f)
                lineTo(15.5f, 14.2f)
            }
            stroke {
                moveTo(8.4f, 9.8f)
                lineTo(5.8f, 13.2f)
                lineTo(11.4f, 13.2f)
                lineTo(10.8f, 20.4f)
                lineTo(13.4f, 17f)
            }
            line(4.5f, 4.5f, 19.5f, 19.5f)
        }
    }

    // endregion
}
