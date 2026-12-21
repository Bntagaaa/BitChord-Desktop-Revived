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
