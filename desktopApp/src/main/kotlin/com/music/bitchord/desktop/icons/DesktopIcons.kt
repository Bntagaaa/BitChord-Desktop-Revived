package com.music.bitchord.desktop.icons

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.music.bitchord.desktop.DesktopPhoneMenuIcons
import com.music.bitchord.ui.icons.BitChordIcons
import com.music.bitchord.ui.icons.SfStyleIcons

/**
 * Centralized semantic icon registry for BitChord Desktop.
 *
 * Maps every desktop semantic action to a single canonical vector from:
 * - [BitChordIcons] (Tier 2: original upstream BitChord iconography)
 * - [SfStyleIcons] (Tier 1/3/4: SF-style & Lucide-derived Compose vectors)
 * - [DesktopPhoneMenuIcons] (Tier 2/4: desktop-native context menu vectors)
 *
 * Direct `androidx.compose.material.icons` usage is prohibited in migrated desktop UI.
 */
object DesktopIcons {

    /** Preserve the supplied SVG viewBox and path geometry for tintable desktop icons. */
    private fun suppliedSvgGlyph(name: String, width: Float, height: Float, data: String): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = (24f * height / width).dp,
            viewportWidth = width,
            viewportHeight = height,
        ).apply {
            addPath(
                pathData = PathParser().parsePathString(data).toNodes(),
                fill = SolidColor(Color.Black),
            )
        }.build()

    /** Optical size tokens matching the desktop visual hierarchy. */
    object Size {
        val Status: Dp = 14.dp
        val Compact: Dp = 16.dp
        val Menu: Dp = 18.dp
        val Toolbar: Dp = 20.dp
        val Navigation: Dp = 22.dp
        val Standard: Dp = 24.dp
    }

    object Navigation {
        val Home: ImageVector get() = BitChordIcons.Home
        val New: ImageVector get() = BitChordIcons.TabExplore
        val Search: ImageVector get() = BitChordIcons.TabSearch
        val SearchField: ImageVector get() = BitChordIcons.Search
        val Radio: ImageVector get() = BitChordIcons.TabRadio
        val Library: ImageVector get() = BitChordIcons.TabLibrary
        val LibraryOutline: ImageVector get() = BitChordIcons.Library
        val Explore: ImageVector get() = BitChordIcons.Explore
        val ChevronRight: ImageVector get() = SfStyleIcons.ChevronRight
        val ChevronLeft: ImageVector get() = SfStyleIcons.ChevronLeft
        val ArrowBack: ImageVector get() = SfStyleIcons.ArrowBack
        val ArrowForward: ImageVector get() = SfStyleIcons.ArrowForward
        val NorthWest: ImageVector get() = SfStyleIcons.NorthWest
        val OpenInNew: ImageVector get() = SfStyleIcons.OpenInNew
        val OpenInFull: ImageVector get() = SfStyleIcons.OpenInFull
        val GridView: ImageVector get() = BitChordIcons.GridView
        /** square.grid.2x2.svg — Content Preferences / Customize Home / Speed dial. */
        val Grid2x2: ImageVector by lazy {
            suppliedSvgGlyph(
                "square_grid_2x2",
                1841f,
                1841f,
                "M191 838H647C774 838 838 775 838 643V195C838 64 774 0 647 0H191C64 0 0 64 0 195V643C0 775 64 838 191 838ZM193 697C158 697 141 679 141 642V195C141 159 158 141 193 141H644C679 141 697 159 697 195V642C697 679 679 697 644 697ZM1195 838H1650C1777 838 1841 775 1841 643V195C1841 64 1777 0 1650 0H1195C1067 0 1003 64 1003 195V643C1003 775 1067 838 1195 838ZM1197 697C1161 697 1144 679 1144 642V195C1144 159 1161 141 1197 141H1648C1683 141 1700 159 1700 195V642C1700 679 1683 697 1648 697ZM191 1841H647C774 1841 838 1778 838 1646V1199C838 1067 774 1004 647 1004H191C64 1004 0 1067 0 1199V1646C0 1778 64 1841 191 1841ZM193 1700C158 1700 141 1682 141 1647V1199C141 1163 158 1145 193 1145H644C679 1145 697 1163 697 1199V1647C697 1682 679 1700 644 1700ZM1195 1841H1650C1777 1841 1841 1778 1841 1646V1199C1841 1067 1777 1004 1650 1004H1195C1067 1004 1003 1067 1003 1199V1646C1003 1778 1067 1841 1195 1841ZM1197 1700C1161 1700 1144 1682 1144 1647V1199C1144 1163 1161 1145 1197 1145H1648C1683 1145 1700 1163 1700 1199V1647C1700 1682 1683 1700 1648 1700Z",
            )
        }
        /** square.grid.3x3.svg — All Playlists / All Spotify Playlists shortcut. */
        val AllPlaylistsGrid: ImageVector by lazy {
            suppliedSvgGlyph(
                "square_grid_3x3",
                1961f,
                1921f,
                "M173 567H394C503 567 567 503 567 390V177C567 64 503 0 394 0H173C64 0 0 64 0 177V390C0 503 64 567 173 567ZM192 430C156 430 138 411 138 373V194C138 157 156 138 192 138H375C410 138 430 157 430 194V373C430 411 410 430 375 430ZM869 567H1091C1200 567 1263 503 1263 390V177C1263 64 1200 0 1091 0H869C760 0 697 64 697 177V390C697 503 760 567 869 567ZM888 430C852 430 834 411 834 373V194C834 157 852 138 888 138H1072C1107 138 1126 157 1126 194V373C1126 411 1107 430 1072 430ZM1567 567H1788C1897 567 1961 503 1961 390V177C1961 64 1897 0 1788 0H1567C1458 0 1394 64 1394 177V390C1394 503 1458 567 1567 567ZM1586 430C1550 430 1531 411 1531 373V194C1531 157 1550 138 1586 138H1769C1804 138 1823 157 1823 194V373C1823 411 1804 430 1769 430ZM173 1244H394C503 1244 567 1181 567 1068V854C567 741 503 677 394 677H173C64 677 0 741 0 854V1068C0 1181 64 1244 173 1244ZM192 1107C156 1107 138 1088 138 1050V870C138 833 156 814 192 814H375C410 814 430 833 430 870V1050C430 1088 410 1107 375 1107ZM869 1244H1091C1200 1244 1263 1181 1263 1068V854C1263 741 1200 677 1091 677H869C760 677 697 741 697 854V1068C697 1181 760 1244 869 1244ZM888 1107C852 1107 834 1088 834 1050V870C834 833 852 814 888 814H1072C1107 814 1126 833 1126 870V1050C1126 1088 1107 1107 1072 1107ZM1567 1244H1788C1897 1244 1961 1181 1961 1068V854C1961 741 1897 677 1788 677H1567C1458 677 1394 741 1394 854V1068C1394 1181 1458 1244 1567 1244ZM1586 1107C1550 1107 1531 1088 1531 1050V870C1531 833 1550 814 1586 814H1769C1804 814 1823 833 1823 870V1050C1823 1088 1804 1107 1769 1107ZM173 1921H394C503 1921 567 1857 567 1744V1531C567 1418 503 1354 394 1354H173C64 1354 0 1418 0 1531V1744C0 1857 64 1921 173 1921ZM192 1783C156 1783 138 1764 138 1727V1548C138 1510 156 1491 192 1491H375C410 1491 430 1510 430 1548V1727C430 1764 410 1783 375 1783ZM869 1921H1091C1200 1921 1263 1857 1263 1744V1531C1263 1418 1200 1354 1091 1354H869C760 1354 697 1418 697 1531V1744C697 1857 760 1921 869 1921ZM888 1783C852 1783 834 1764 834 1727V1548C834 1510 852 1491 888 1491H1072C1107 1491 1126 1510 1126 1548V1727C1126 1764 1107 1783 1072 1783ZM1567 1921H1788C1897 1921 1961 1857 1961 1744V1531C1961 1418 1897 1354 1788 1354H1567C1458 1354 1394 1418 1394 1531V1744C1394 1857 1458 1921 1567 1921ZM1586 1783C1550 1783 1531 1764 1531 1727V1548C1531 1510 1550 1491 1586 1491H1769C1804 1491 1823 1510 1823 1548V1727C1823 1764 1804 1783 1769 1783Z",
            )
        }
        val ListView: ImageVector get() = BitChordIcons.ListView
        val Sort: ImageVector get() = SfStyleIcons.Sort
        val Menu: ImageVector get() = SfStyleIcons.ChevronsUpDown
    }

    object Player {
        val Play: ImageVector get() = SfStyleIcons.Play
        val Pause: ImageVector get() = SfStyleIcons.Pause
        val PlayCircle: ImageVector get() = SfStyleIcons.PlayCircle
        val FastForward: ImageVector get() = SfStyleIcons.FastForward
        val FastRewind: ImageVector get() = SfStyleIcons.FastRewind
        val Shuffle: ImageVector get() = BitChordIcons.Shuffle
        val Repeat: ImageVector get() = BitChordIcons.Repeat
        val RepeatOne: ImageVector get() = BitChordIcons.RepeatOne
        val Infinity: ImageVector get() = BitChordIcons.Infinity
        /** infinity.svg — AutoPlay setting icon. */
        val Autoplay: ImageVector by lazy {
            suppliedSvgGlyph(
                "autoplay_infinity",
                2607f,
                1192f,
                "M0 596C0 958 227 1192 560 1192C741 1192 891 1115 1056 956L1304 718L1551 956C1717 1115 1867 1192 2047 1192C2380 1192 2607 958 2607 596C2607 234 2380 0 2047 0C1867 0 1717 77 1551 236L1304 474L1056 236C891 77 741 0 560 0C227 0 0 234 0 596ZM181 596C181 343 336 181 560 181C688 181 800 243 929 364L1177 596L928 828C799 948 688 1011 560 1011C336 1011 181 849 181 596ZM1430 596 1678 364C1807 243 1919 181 2047 181C2272 181 2426 343 2426 596C2426 849 2272 1011 2047 1011C1919 1011 1808 948 1679 828Z",
            )
        }
        val Queue: ImageVector get() = BitChordIcons.Queue
        /** sidebar.squares.trailing.svg — opens the Now Playing details panel. */
        val NowPlayingDetails: ImageVector by lazy {
            suppliedSvgGlyph("sidebar_squares_trailing", 2358f, 1841f, "M1442 1712H1599V132H1442ZM422 1841H1961C2213 1841 2358 1689 2358 1419V423C2358 153 2213 0 1961 0H422C153 0 0 153 0 423V1419C0 1689 153 1841 422 1841ZM423 1680C257 1680 161 1585 161 1419V423C161 257 257 161 423 161H1935C2101 161 2197 257 2197 423V1419C2197 1585 2101 1680 1935 1680ZM1993 640C2020 640 2039 622 2039 595V408C2039 380 2021 362 1993 362H1804C1778 362 1759 380 1759 408V595C1759 622 1779 640 1804 640ZM1993 1060C2020 1060 2039 1040 2039 1015V826C2039 800 2021 780 1993 780H1804C1778 780 1759 800 1759 826V1015C1759 1040 1779 1060 1804 1060ZM1993 1478C2020 1478 2039 1460 2039 1433V1246C2039 1219 2021 1200 1993 1200H1804C1778 1200 1759 1219 1759 1246V1433C1759 1460 1779 1478 1804 1478Z")
        }
        val QueueMusic: ImageVector get() = SfStyleIcons.QueueMusic
        val Lyrics: ImageVector get() = SfStyleIcons.Notes
        val LyricsOutline: ImageVector get() = BitChordIcons.Lyrics
        val Favorite: ImageVector get() = BitChordIcons.Heart
        val FavoriteFilled: ImageVector get() = BitChordIcons.HeartFilled
        val Like: ImageVector get() = SfStyleIcons.Star
        val LikeFilled: ImageVector get() = SfStyleIcons.StarFilled
        val Dislike: ImageVector get() = DesktopPhoneMenuIcons.BrokenHeart
        val DislikeFilled: ImageVector get() = DesktopPhoneMenuIcons.BrokenHeartFilled
        val MusicNote: ImageVector get() = BitChordIcons.MusicNote
        val MusicVideo: ImageVector get() = SfStyleIcons.Videocam
        /** video.svg — Artist looping video / video preferences. */
        val VideoCamera: ImageVector by lazy {
            suppliedSvgGlyph(
                "video_camera",
                2474f,
                1644f,
                "M390 1644H1435C1679 1644 1825 1502 1825 1258V385C1825 142 1679 0 1435 0H390C157 0 0 142 0 385V1258C0 1502 146 1644 390 1644ZM418 1493C254 1493 161 1408 161 1235V409C161 235 254 150 418 150H1407C1570 150 1664 235 1664 409V1235C1664 1408 1570 1493 1407 1493ZM1802 542V732L2278 339C2287 332 2293 327 2302 327C2314 327 2319 337 2319 351V1293C2319 1307 2314 1316 2302 1316C2293 1316 2287 1311 2278 1305L1802 912V1101L2203 1441C2243 1474 2287 1497 2328 1497C2416 1497 2474 1432 2474 1339V305C2474 212 2416 147 2328 147C2287 147 2243 170 2203 203Z",
            )
        }
        val SleepTimer: ImageVector get() = SfStyleIcons.SleepTimer
        val StartRadio: ImageVector get() = SfStyleIcons.Radio
    }

    object Actions {
        val Share: ImageVector get() = SfStyleIcons.Share
        val Download: ImageVector get() = SfStyleIcons.Download
        val Downloaded: ImageVector get() = SfStyleIcons.DownloadDone
        val Delete: ImageVector get() = SfStyleIcons.Delete
        val DeleteSweep: ImageVector get() = SfStyleIcons.DeleteSweep
        val Edit: ImageVector get() = SfStyleIcons.Edit
        val Add: ImageVector get() = BitChordIcons.Plus
        val AddToPlaylist: ImageVector get() = SfStyleIcons.PlaylistAdd
        val RemoveFromPlaylist: ImageVector get() = SfStyleIcons.RemoveCircle
        val PlaylistPlay: ImageVector get() = SfStyleIcons.PlaylistPlay
        val PlaylistAdd: ImageVector get() = SfStyleIcons.PlaylistAdd
        val PlayNext: ImageVector get() = SfStyleIcons.PlayNext
        val PlayLast: ImageVector get() = SfStyleIcons.PlayLast
        val Pin: ImageVector get() = BitChordIcons.Pin
        val More: ImageVector get() = SfStyleIcons.MoreHorizontal
        val MoreVertical: ImageVector get() = SfStyleIcons.MoreVertical
        val Copy: ImageVector get() = SfStyleIcons.Copy
        val Paste: ImageVector get() = SfStyleIcons.Paste
        val Refresh: ImageVector get() = SfStyleIcons.Refresh
        val Undo: ImageVector get() = SfStyleIcons.Undo
        val Close: ImageVector get() = SfStyleIcons.Close
        val Check: ImageVector get() = BitChordIcons.Check
        val CheckCircle: ImageVector get() = SfStyleIcons.CheckCircle
        val RemoveCircle: ImageVector get() = SfStyleIcons.RemoveCircle
        val Link: ImageVector get() = SfStyleIcons.Link
        val DragHandle: ImageVector get() = SfStyleIcons.DragHandle
        val ViewArtist: ImageVector get() = SfStyleIcons.Artist
        val ViewAlbum: ImageVector get() = SfStyleIcons.Album
        /** checklist.svg — Queue multi-select action. */
        val Checklist: ImageVector by lazy {
            suppliedSvgGlyph(
                "checklist",
                2242f,
                2020f,
                "M431 2020C666 2020 862 1824 862 1589C862 1352 666 1157 431 1157C195 1157 0 1353 0 1589C0 1824 196 2020 431 2020ZM431 1874C276 1874 146 1743 146 1589C146 1434 277 1303 431 1303C585 1303 716 1434 716 1589C716 1743 585 1874 431 1874ZM1166 513H2160C2205 513 2242 477 2242 432C2242 387 2205 352 2160 352H1166C1120 352 1085 387 1085 432C1085 477 1120 513 1166 513ZM1166 1669H2160C2205 1669 2242 1634 2242 1589C2242 1543 2205 1508 2160 1508H1166C1120 1508 1085 1543 1085 1589C1085 1634 1120 1669 1166 1669ZM431 863C666 863 862 666 862 431C862 195 666 0 431 0C195 0 0 195 0 431C0 666 196 863 431 863ZM380 663C359 663 345 652 330 635L218 500C209 488 205 477 205 461C205 432 227 409 254 409C273 409 287 417 300 434L378 533L556 247C568 229 583 219 601 219C629 219 653 241 653 266C653 280 649 292 640 307L431 635C420 653 402 663 380 663Z",
            )
        }
        /** arrow.up.arrow.down.svg — Reorder playlist items. */
        val Reorder: ImageVector by lazy {
            suppliedSvgGlyph(
                "arrow_up_arrow_down",
                2363f,
                1931f,
                "M1833 1747 1852 1426V90C1852 38 1815 1 1763 1C1711 1 1673 38 1673 90V1426L1695 1747C1699 1792 1731 1816 1764 1816C1798 1816 1830 1792 1833 1747ZM1314 1256C1297 1239 1277 1230 1252 1230C1200 1230 1163 1266 1163 1319C1163 1341 1174 1367 1192 1385L1696 1900C1733 1939 1792 1941 1830 1900L2334 1385C2352 1367 2363 1341 2363 1319C2363 1266 2326 1230 2274 1230C2248 1230 2229 1239 2212 1256L2004 1471L1763 1753L1522 1471ZM670 184C667 139 634 115 601 115C568 115 536 139 532 184L510 504V1840C510 1892 547 1930 600 1930C652 1930 689 1892 689 1840V504ZM151 675 359 460 600 177 840 460 1049 675C1066 692 1085 700 1111 700C1163 700 1199 665 1199 612C1199 589 1189 563 1171 546L667 30C628 -10 570 -9 533 30L28 546C11 563 0 589 0 612C0 665 36 700 88 700C114 700 134 692 151 675Z",
            )
        }
    }

    object Audio {
        val AirPlay: ImageVector get() = BitChordIcons.AirPlay
        val Headphones: ImageVector get() = SfStyleIcons.Headphones
        val Speaker: ImageVector get() = SfStyleIcons.Speaker
        val Cast: ImageVector get() = SfStyleIcons.Cast
        val CastConnected: ImageVector get() = SfStyleIcons.CastConnected
        val Bluetooth: ImageVector get() = SfStyleIcons.Bluetooth
        val Usb: ImageVector get() = SfStyleIcons.Usb
        val VolumeUp: ImageVector get() = SfStyleIcons.VolumeUp
        val VolumeDown: ImageVector get() = SfStyleIcons.VolumeDown
        val VolumeOff: ImageVector get() = SfStyleIcons.VolumeOff
        val GraphicEq: ImageVector get() = SfStyleIcons.GraphicEq
        /** waveform.svg — Loudness normalization / audio waveform. */
        val Waveform: ImageVector by lazy {
            suppliedSvgGlyph(
                "waveform",
                1843f,
                2089f,
                "M79 1277C126 1277 161 1241 161 1196V893C161 848 126 811 79 811C34 811 0 848 0 893V1196C0 1241 34 1277 79 1277ZM416 1686C462 1686 497 1650 497 1605V484C497 439 462 402 416 402C371 402 336 439 336 484V1605C336 1650 371 1686 416 1686ZM752 2089C798 2089 834 2053 834 2008V81C834 36 798 0 752 0C707 0 673 36 673 81V2008C673 2053 707 2089 752 2089ZM1089 1564C1135 1564 1170 1529 1170 1484V605C1170 560 1135 524 1089 524C1043 524 1009 560 1009 605V1484C1009 1529 1043 1564 1089 1564ZM1426 1867C1471 1867 1506 1831 1506 1787V302C1506 258 1471 221 1426 221C1379 221 1345 258 1345 302V1787C1345 1831 1379 1867 1426 1867ZM1762 1363C1807 1363 1843 1327 1843 1283V806C1843 762 1807 725 1762 725C1716 725 1682 762 1682 806V1283C1682 1327 1716 1363 1762 1363Z",
            )
        }
        val Equalizer: ImageVector get() = SfStyleIcons.Tune
        val HighQuality: ImageVector get() = SfStyleIcons.HighQuality
        val SurroundSound: ImageVector get() = SfStyleIcons.SurroundSound
        val Phone: ImageVector get() = SfStyleIcons.Phone
        val Tv: ImageVector get() = SfStyleIcons.Tv
        val Watch: ImageVector get() = SfStyleIcons.Watch
        val Car: ImageVector get() = SfStyleIcons.Car
    }

    object Window {
        /** pip.enter.svg — shared by the expanded, compact, and overflow player controls. */
        val PictureInPicture: ImageVector by lazy {
            suppliedSvgGlyph("pip_enter", 2591f, 2095f, "M314 1632H1054V1471H316C216 1471 161 1417 161 1313V319C161 215 216 161 316 161H1770C1869 161 1925 215 1925 319V898H2086V310C2086 104 1981 0 1773 0H314C104 0 0 104 0 310V1322C0 1528 104 1632 314 1632ZM1295 2095H2278C2486 2095 2591 1991 2591 1785V1137C2591 931 2486 827 2278 827H1295C1086 827 981 930 981 1137V1785C981 1991 1086 2095 1295 2095ZM787 426C783 395 744 361 705 401L594 511L431 347C407 323 367 323 343 347C319 371 319 411 343 435L507 598L397 709C357 748 391 787 422 791L783 847C801 850 817 844 829 833C840 821 846 805 843 787Z")
        }
        val Fullscreen: ImageVector get() = SfStyleIcons.Fullscreen
        val ExitFullscreen: ImageVector get() = SfStyleIcons.FullscreenExit
        val ExpandLess: ImageVector get() = SfStyleIcons.ChevronUp
        val ExpandMore: ImageVector get() = SfStyleIcons.ChevronDown
    }

    object Settings {
        val General: ImageVector get() = SfStyleIcons.Settings
        val Tune: ImageVector get() = SfStyleIcons.Tune
        val Account: ImageVector get() = SfStyleIcons.Person
        val ManageAccounts: ImageVector get() = SfStyleIcons.ManageAccounts
        val Folder: ImageVector get() = SfStyleIcons.Folder
        val Storage: ImageVector get() = SfStyleIcons.Storage
        val Cached: ImageVector get() = SfStyleIcons.Cached
        val Language: ImageVector get() = SfStyleIcons.Language
        val Translate: ImageVector get() = SfStyleIcons.Translate
        val Extension: ImageVector get() = SfStyleIcons.Extension
        val Lock: ImageVector get() = SfStyleIcons.Lock
        val LockOpen: ImageVector get() = SfStyleIcons.LockOpen
        val VisibilityOff: ImageVector get() = SfStyleIcons.VisibilityOff
        /** gauge.with.dots.needle.67percent.svg — Performance settings category. */
        val Performance: ImageVector by lazy {
            suppliedSvgGlyph("gauge_with_dots_needle_67percent", 2040f, 2040f, "M613 1508C660 1508 699 1469 699 1422C699 1375 660 1336 613 1336C566 1336 527 1375 527 1422C527 1469 566 1508 613 1508ZM444 1106C491 1106 530 1067 530 1020C530 973 491 934 444 934C397 934 358 973 358 1020C358 1067 397 1106 444 1106ZM613 704C660 704 699 665 699 618C699 570 660 532 613 532C566 532 527 570 527 618C527 665 566 704 613 704ZM1019 532C1066 532 1105 493 1105 446C1105 399 1066 360 1019 360C972 360 933 399 933 446C933 493 972 532 1019 532ZM1592 1106C1639 1106 1678 1067 1678 1020C1678 973 1639 934 1592 934C1545 934 1506 973 1506 1020C1506 1067 1545 1106 1592 1106ZM1423 1508C1470 1508 1509 1469 1509 1422C1509 1375 1470 1336 1423 1336C1376 1336 1337 1375 1337 1422C1337 1469 1376 1508 1423 1508ZM858 1174C923 1239 1017 1239 1083 1174C1095 1162 1114 1135 1126 1119L1462 634C1479 610 1474 587 1460 572C1445 558 1421 553 1397 569L912 906C896 917 870 936 858 948C792 1014 792 1108 858 1174ZM1020 2040C1583 2040 2040 1583 2040 1020C2040 457 1583 0 1020 0C457 0 0 457 0 1020C0 1583 457 2040 1020 2040ZM1020 1870C550 1870 170 1490 170 1020C170 550 550 170 1020 170C1490 170 1870 550 1870 1020C1870 1490 1490 1870 1020 1870Z")
        }
        val FrameRate: ImageVector get() = BitChordIcons.FrameRate
        val Bug: ImageVector get() = SfStyleIcons.Bug
        val Upgrade: ImageVector get() = SfStyleIcons.Upgrade
        val Appearance: ImageVector get() = SfStyleIcons.Appearance
        /** square.2.layers.3d.top.filled.svg — Liquid Glass appearance toggle. */
        val LiquidGlass: ImageVector by lazy {
            suppliedSvgGlyph(
                "square_2_layers_3d_top_filled",
                2044f,
                2088f,
                "M1237 1107 1827 1444C1832 1446 1835 1449 1835 1454C1835 1459 1832 1461 1827 1464L1066 1899C1050 1908 1036 1913 1022 1913C1008 1913 994 1908 977 1899L216 1464C212 1461 209 1459 209 1454C209 1449 212 1446 216 1444L833 1091L667 994L112 1315C31 1363 0 1399 0 1454C0 1509 31 1545 112 1592L895 2047C943 2075 981 2088 1022 2088C1062 2088 1101 2075 1149 2047L1931 1592C2012 1545 2044 1509 2044 1454C2044 1399 2012 1363 1931 1315L1401 1008ZM1022 1268C1062 1268 1101 1255 1149 1227L1931 773C2012 725 2044 689 2044 634C2044 579 2012 543 1931 496L1149 41C1101 13 1062 0 1022 0C981 0 943 13 895 41L112 496C31 543 0 579 0 634C0 689 31 725 112 773L895 1227C943 1255 981 1268 1022 1268Z",
            )
        }
        /** rectangle.leadinghalf.filled.svg — Sidebar glow appearance toggle. */
        val SidebarGlow: ImageVector by lazy {
            suppliedSvgGlyph(
                "rectangle_leadinghalf_filled",
                2358f,
                1841f,
                "M0 1532C0 1738 105 1841 314 1841H2044C2254 1841 2358 1738 2358 1532V310C2358 104 2254 0 2044 0H314C105 0 0 104 0 310ZM1181 1680V161H2042C2141 161 2197 215 2197 319V1523C2197 1627 2141 1680 2042 1680Z",
            )
        }
        val Wifi: ImageVector get() = SfStyleIcons.Wifi
        val Sliders: ImageVector get() = SfStyleIcons.Sliders
        val Font: ImageVector get() = SfStyleIcons.Font
        val BlurOn: ImageVector get() = SfStyleIcons.BlurOn
        val BarChart: ImageVector get() = SfStyleIcons.BarChart
        val History: ImageVector get() = SfStyleIcons.History
        val Brightness: ImageVector get() = SfStyleIcons.Brightness
        val Animation: ImageVector get() = SfStyleIcons.Animation
        val Miscellaneous: ImageVector get() = SfStyleIcons.Miscellaneous
        /** pencil.tip.svg — Artist signatures toggle. */
        val SignatureNib: ImageVector by lazy {
            suppliedSvgGlyph(
                "pencil_tip",
                1261f,
                1889f,
                "M81 1889C128 1889 151 1864 159 1823L357 815L257 896H1003L903 815L1101 1823C1109 1864 1132 1889 1179 1889C1246 1889 1269 1843 1258 1789L1071 837C1059 774 1006 728 945 728H316C255 728 202 774 190 837L3 1789C-8 1843 16 1889 81 1889ZM294 809H967L718 66C703 24 675 0 632 0C587 0 556 24 542 66Z",
            )
        }
        /** server.rack.svg — Network & Servers category / Connect Server. */
        val ServerRack: ImageVector by lazy {
            suppliedSvgGlyph(
                "server_rack",
                2358f,
                1841f,
                "M1845 493C1914 491 1972 434 1972 365C1972 295 1914 236 1845 236C1777 236 1718 295 1718 365C1718 434 1777 494 1845 493ZM1845 1047C1914 1045 1972 988 1972 919C1972 849 1914 790 1845 790C1777 790 1718 849 1718 919C1718 988 1777 1048 1845 1047ZM1845 1601C1914 1599 1972 1542 1972 1473C1972 1403 1914 1344 1845 1344C1777 1344 1718 1403 1718 1473C1718 1542 1777 1602 1845 1601ZM2271 719V568H90V719ZM2271 1275V1124H90V1275ZM314 1841H2044C2254 1841 2358 1738 2358 1532V310C2358 104 2254 0 2044 0H314C105 0 0 104 0 310V1532C0 1738 105 1841 314 1841ZM316 1680C216 1680 161 1627 161 1523V319C161 215 216 161 316 161H2042C2141 161 2197 215 2197 319V1523C2197 1627 2141 1680 2042 1680Z",
            )
        }
        /** externaldrive.connected.to.line.below.svg — SMB / NAS share. */
        val NetworkDrive: ImageVector by lazy {
            suppliedSvgGlyph(
                "externaldrive_connected_to_line_below",
                2120f,
                2212f,
                "M0 1127C0 1363 183 1537 432 1537H1688C1937 1537 2120 1363 2120 1127C2120 1059 2102 997 2078 941L1777 220C1718 77 1597 0 1430 0H690C524 0 401 77 342 220L42 941C17 999 0 1060 0 1127ZM310 735 497 264C529 182 598 140 698 140H1423C1523 140 1592 182 1624 264L1811 735C1772 723 1731 716 1688 716H432C389 716 348 723 310 735ZM159 1127C159 980 271 876 432 876H1688C1849 876 1961 980 1961 1127C1961 1284 1859 1378 1688 1378H432C271 1378 159 1274 159 1127ZM1568 1127C1568 1192 1621 1246 1687 1245C1751 1244 1805 1191 1805 1127C1805 1063 1750 1009 1687 1009C1623 1009 1568 1063 1568 1127ZM962 1978H1123V1378H962ZM211 2058H1874C1918 2058 1955 2022 1955 1978C1955 1934 1918 1897 1874 1897H211C167 1897 131 1934 131 1978C131 2022 167 2058 211 2058ZM1043 2212C1170 2212 1275 2107 1275 1979C1275 1852 1170 1747 1043 1747C915 1747 810 1852 810 1979C810 2107 915 2212 1043 2212Z",
            )
        }
        /** globe.svg — WebDAV / web server library. */
        val Globe: ImageVector by lazy {
            suppliedSvgGlyph(
                "globe",
                2040f,
                2040f,
                "M1020 1984C1298 1984 1525 1573 1525 1022C1525 468 1299 57 1020 57C741 57 515 468 515 1022C515 1573 742 1984 1020 1984ZM1020 1862C824 1862 649 1468 649 1022C649 568 824 178 1020 178C1216 178 1391 568 1391 1022C1391 1468 1216 1862 1020 1862ZM1020 2011C1056 2011 1086 1981 1086 1945V104C1086 68 1056 38 1020 38C984 38 955 68 955 104V1945C955 1981 984 2011 1020 2011ZM398 1690C532 1584 747 1527 1020 1527C1293 1527 1508 1584 1642 1690C1671 1713 1709 1716 1735 1691C1760 1666 1762 1625 1734 1600C1600 1479 1328 1396 1020 1396C712 1396 440 1479 306 1600C278 1625 280 1666 305 1691C331 1716 369 1713 398 1690ZM120 1085H1940C1976 1085 2006 1056 2006 1020C2006 984 1976 954 1940 954H120C84 954 54 984 54 1020C54 1056 84 1085 120 1085ZM1020 649C1328 649 1600 566 1734 445C1762 419 1760 379 1735 354C1709 329 1671 332 1642 355C1508 460 1293 518 1020 518C747 518 532 460 398 355C369 332 331 329 305 354C280 379 278 419 306 445C440 566 712 649 1020 649ZM1020 2040C1583 2040 2040 1583 2040 1020C2040 457 1583 0 1020 0C457 0 0 457 0 1020C0 1583 457 2040 1020 2040ZM1020 1904C532 1904 136 1508 136 1020C136 532 532 136 1020 136C1508 136 1904 532 1904 1020C1904 1508 1508 1904 1020 1904Z",
            )
        }
    }

    object Status {
        val Info: ImageVector get() = SfStyleIcons.Info
        val Error: ImageVector get() = SfStyleIcons.Error
        val Groups: ImageVector get() = SfStyleIcons.Groups
        val LibraryMusic: ImageVector get() = SfStyleIcons.LibraryMusic
        val Schedule: ImageVector get() = BitChordIcons.Clock
        val Sparkles: ImageVector get() = SfStyleIcons.Sparkles
        val Instrumental: ImageVector get() = BitChordIcons.Instrumental
    }
}

/**
 * Reusable desktop icon composable with consistent sizing, tint, and disabled alpha.
 */
@Composable
fun DesktopIcon(
    imageVector: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = DesktopIcons.Size.Standard,
    tint: Color = LocalContentColor.current,
    enabled: Boolean = true,
    alpha: Float = 1f,
) {
    val effectiveAlpha = if (enabled) alpha else (alpha * 0.38f)
    Icon(
        imageVector = imageVector,
        contentDescription = contentDescription,
        tint = if (effectiveAlpha < 1f) tint.copy(alpha = tint.alpha * effectiveAlpha) else tint,
        modifier = modifier.size(size),
    )
}

/**
 * Reusable desktop icon composable for [Painter] resources (e.g. brand marks or transport SVGs).
 */
@Composable
fun DesktopIcon(
    painter: Painter,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = DesktopIcons.Size.Standard,
    tint: Color = LocalContentColor.current,
    enabled: Boolean = true,
    alpha: Float = 1f,
) {
    val effectiveAlpha = if (enabled) alpha else (alpha * 0.38f)
    Icon(
        painter = painter,
        contentDescription = contentDescription,
        tint = if (effectiveAlpha < 1f) tint.copy(alpha = tint.alpha * effectiveAlpha) else tint,
        modifier = modifier.size(size),
    )
}
