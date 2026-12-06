package saien.quotadog.app.components

import androidx.compose.foundation.layout.size
import androidx.compose.material.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.ArrowDownWideNarrow
import com.composables.icons.lucide.ArrowUpNarrowWide
import com.composables.icons.lucide.Check
import com.composables.icons.lucide.ChevronDown
import com.composables.icons.lucide.ChevronRight
import com.composables.icons.lucide.ChevronUp
import com.composables.icons.lucide.CircleAlert
import com.composables.icons.lucide.Ellipsis
import com.composables.icons.lucide.Gauge
import com.composables.icons.lucide.GripVertical
import com.composables.icons.lucide.Image
import com.composables.icons.lucide.Info
import com.composables.icons.lucide.Laptop
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Minus
import com.composables.icons.lucide.MonitorSmartphone
import com.composables.icons.lucide.Pause
import com.composables.icons.lucide.Pencil
import com.composables.icons.lucide.Play
import com.composables.icons.lucide.Plus
import com.composables.icons.lucide.QrCode
import com.composables.icons.lucide.RefreshCw
import com.composables.icons.lucide.Smartphone
import com.composables.icons.lucide.Trash2
import com.composables.icons.lucide.X

/**
 * Thin wrappers around Lucide Compose Multiplatform icons, keeping the app's local naming
 * and default sizing stable at call sites.
 */

@Composable
internal fun QdLucideIcon(
    imageVector: ImageVector,
    modifier: Modifier = Modifier,
    size: Dp = 18.dp,
    tint: Color = Color.Black,
) {
    Icon(
        imageVector = imageVector,
        contentDescription = null,
        tint = tint,
        modifier = modifier.size(size),
    )
}

@Composable
fun QdRefreshIcon(modifier: Modifier = Modifier, size: Dp = 18.dp, tint: Color = Color.Black) {
    QdLucideIcon(Lucide.RefreshCw, modifier, size, tint)
}

@Composable
fun QdPlusIcon(modifier: Modifier = Modifier, size: Dp = 18.dp, tint: Color = Color.Black) {
    QdLucideIcon(Lucide.Plus, modifier, size, tint)
}

@Composable
fun QdMoreIcon(modifier: Modifier = Modifier, size: Dp = 18.dp, tint: Color = Color.Black) {
    QdLucideIcon(Lucide.Ellipsis, modifier, size, tint)
}

@Composable
fun QdChevronRightIcon(modifier: Modifier = Modifier, size: Dp = 16.dp, tint: Color = Color.Black) {
    QdLucideIcon(Lucide.ChevronRight, modifier, size, tint)
}

@Composable
fun QdCloseIcon(modifier: Modifier = Modifier, size: Dp = 18.dp, tint: Color = Color.Black) {
    QdLucideIcon(Lucide.X, modifier, size, tint)
}

@Composable
fun QdAlertIcon(modifier: Modifier = Modifier, size: Dp = 18.dp, tint: Color = Color.Black) {
    QdLucideIcon(Lucide.CircleAlert, modifier, size, tint)
}

@Composable
fun QdGaugeIcon(modifier: Modifier = Modifier, size: Dp = 28.dp, tint: Color = Color.Black) {
    QdLucideIcon(Lucide.Gauge, modifier, size, tint)
}

@Composable
fun QdCheckIcon(modifier: Modifier = Modifier, size: Dp = 16.dp, tint: Color = Color.Black) {
    QdLucideIcon(Lucide.Check, modifier, size, tint)
}

@Composable
fun QdMinusIcon(modifier: Modifier = Modifier, size: Dp = 16.dp, tint: Color = Color.Black) {
    QdLucideIcon(Lucide.Minus, modifier, size, tint)
}

@Composable
fun QdChevronUpIcon(modifier: Modifier = Modifier, size: Dp = 16.dp, tint: Color = Color.Black) {
    QdLucideIcon(Lucide.ChevronUp, modifier, size, tint)
}

@Composable
fun QdChevronDownIcon(modifier: Modifier = Modifier, size: Dp = 16.dp, tint: Color = Color.Black) {
    QdLucideIcon(Lucide.ChevronDown, modifier, size, tint)
}

@Composable
fun QdGripVerticalIcon(modifier: Modifier = Modifier, size: Dp = 16.dp, tint: Color = Color.Black) {
    QdLucideIcon(Lucide.GripVertical, modifier, size, tint)
}

@Composable
fun QdSortAscendingIcon(modifier: Modifier = Modifier, size: Dp = 16.dp, tint: Color = Color.Black) {
    QdLucideIcon(Lucide.ArrowUpNarrowWide, modifier, size, tint)
}

@Composable
fun QdSortDescendingIcon(modifier: Modifier = Modifier, size: Dp = 16.dp, tint: Color = Color.Black) {
    QdLucideIcon(Lucide.ArrowDownWideNarrow, modifier, size, tint)
}

@Composable
fun QdDevicesIcon(modifier: Modifier = Modifier, size: Dp = 18.dp, tint: Color = Color.Black) {
    QdLucideIcon(Lucide.MonitorSmartphone, modifier, size, tint)
}

@Composable
fun QdSmartphoneIcon(modifier: Modifier = Modifier, size: Dp = 18.dp, tint: Color = Color.Black) {
    QdLucideIcon(Lucide.Smartphone, modifier, size, tint)
}

@Composable
fun QdLaptopIcon(modifier: Modifier = Modifier, size: Dp = 18.dp, tint: Color = Color.Black) {
    QdLucideIcon(Lucide.Laptop, modifier, size, tint)
}

@Composable
fun QdQrCodeIcon(modifier: Modifier = Modifier, size: Dp = 16.dp, tint: Color = Color.Black) {
    QdLucideIcon(Lucide.QrCode, modifier, size, tint)
}

@Composable
fun QdImageIcon(modifier: Modifier = Modifier, size: Dp = 16.dp, tint: Color = Color.Black) {
    QdLucideIcon(Lucide.Image, modifier, size, tint)
}

@Composable
fun QdPencilIcon(modifier: Modifier = Modifier, size: Dp = 15.dp, tint: Color = Color.Black) {
    QdLucideIcon(Lucide.Pencil, modifier, size, tint)
}

@Composable
fun QdTrashIcon(modifier: Modifier = Modifier, size: Dp = 15.dp, tint: Color = Color.Black) {
    QdLucideIcon(Lucide.Trash2, modifier, size, tint)
}

@Composable
fun QdInfoIcon(modifier: Modifier = Modifier, size: Dp = 15.dp, tint: Color = Color.Black) {
    QdLucideIcon(Lucide.Info, modifier, size, tint)
}

@Composable
fun QdPauseIcon(modifier: Modifier = Modifier, size: Dp = 15.dp, tint: Color = Color.Black) {
    QdLucideIcon(Lucide.Pause, modifier, size, tint)
}

@Composable
fun QdPlayIcon(modifier: Modifier = Modifier, size: Dp = 15.dp, tint: Color = Color.Black) {
    QdLucideIcon(Lucide.Play, modifier, size, tint)
}
