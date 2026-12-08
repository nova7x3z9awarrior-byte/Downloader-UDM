package com.example.ui.icons

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Pixelarticons-style crisp 24x24 geometric pixel vectors matching the reference screenshots.
 */
object UdmPixelIcons {

  private fun pixelIcon(name: String, block: ImageVector.Builder.() -> Unit): ImageVector =
    ImageVector.Builder(
      name = name,
      defaultWidth = 24.dp,
      defaultHeight = 24.dp,
      viewportWidth = 24f,
      viewportHeight = 24f
    ).apply(block).build()

  val Transfers: ImageVector by lazy {
    pixelIcon("Transfers") {
      path(fill = SolidColor(Color.White)) {
        // Left up-arrow pixel bar
        moveTo(7f, 4f); lineTo(9f, 4f); lineTo(9f, 6f); lineTo(11f, 6f); lineTo(11f, 8f)
        lineTo(13f, 8f); lineTo(13f, 10f); lineTo(9f, 10f); lineTo(9f, 18f); lineTo(7f, 18f)
        lineTo(7f, 10f); lineTo(3f, 10f); lineTo(3f, 8f); lineTo(5f, 8f); lineTo(5f, 6f)
        lineTo(7f, 6f); close()
        // Right down-arrow pixel bar
        moveTo(15f, 6f); lineTo(17f, 6f); lineTo(17f, 14f); lineTo(21f, 14f); lineTo(21f, 16f)
        lineTo(19f, 16f); lineTo(19f, 18f); lineTo(17f, 18f); lineTo(17f, 20f); lineTo(15f, 20f)
        lineTo(15f, 18f); lineTo(13f, 18f); lineTo(13f, 16f); lineTo(11f, 16f); lineTo(11f, 14f)
        lineTo(15f, 14f); close()
      }
    }
  }

  val Search: ImageVector by lazy {
    pixelIcon("Search") {
      path(fill = SolidColor(Color.White)) {
        moveTo(6f, 4f); lineTo(14f, 4f); lineTo(14f, 6f); lineTo(6f, 6f); close()
        moveTo(4f, 6f); lineTo(6f, 6f); lineTo(6f, 14f); lineTo(4f, 14f); close()
        moveTo(14f, 6f); lineTo(16f, 6f); lineTo(16f, 14f); lineTo(14f, 14f); close()
        moveTo(6f, 14f); lineTo(14f, 14f); lineTo(14f, 16f); lineTo(6f, 16f); close()
        moveTo(14f, 14f); lineTo(16f, 14f); lineTo(16f, 16f); lineTo(14f, 16f); close()
        moveTo(16f, 16f); lineTo(18f, 16f); lineTo(18f, 18f); lineTo(16f, 18f); close()
        moveTo(18f, 18f); lineTo(20f, 18f); lineTo(20f, 20f); lineTo(18f, 20f); close()
      }
    }
  }

  val Globe: ImageVector by lazy {
    pixelIcon("Globe") {
      path(fill = SolidColor(Color.White)) {
        moveTo(6f, 3f); lineTo(18f, 3f); lineTo(18f, 5f); lineTo(6f, 5f); close()
        moveTo(4f, 5f); lineTo(6f, 5f); lineTo(6f, 19f); lineTo(4f, 19f); close()
        moveTo(18f, 5f); lineTo(20f, 5f); lineTo(20f, 19f); lineTo(18f, 19f); close()
        moveTo(6f, 19f); lineTo(18f, 19f); lineTo(18f, 21f); lineTo(6f, 21f); close()
        moveTo(9f, 5f); lineTo(11f, 5f); lineTo(11f, 19f); lineTo(9f, 19f); close()
        moveTo(13f, 5f); lineTo(15f, 5f); lineTo(15f, 19f); lineTo(13f, 19f); close()
        moveTo(6f, 8f); lineTo(18f, 8f); lineTo(18f, 10f); lineTo(6f, 10f); close()
        moveTo(6f, 14f); lineTo(18f, 14f); lineTo(18f, 16f); lineTo(6f, 16f); close()
      }
    }
  }

  val Settings: ImageVector by lazy {
    pixelIcon("Settings") {
      path(fill = SolidColor(Color.White)) {
        moveTo(9f, 2f); lineTo(15f, 2f); lineTo(15f, 5f); lineTo(17f, 5f); lineTo(17f, 3f)
        lineTo(19f, 3f); lineTo(21f, 5f); lineTo(21f, 7f); lineTo(19f, 7f); lineTo(19f, 9f)
        lineTo(22f, 9f); lineTo(22f, 15f); lineTo(19f, 15f); lineTo(19f, 17f); lineTo(21f, 17f)
        lineTo(21f, 19f); lineTo(19f, 21f); lineTo(17f, 21f); lineTo(17f, 19f); lineTo(15f, 19f)
        lineTo(15f, 22f); lineTo(9f, 22f); lineTo(9f, 19f); lineTo(7f, 19f); lineTo(7f, 21f)
        lineTo(5f, 21f); lineTo(3f, 19f); lineTo(3f, 17f); lineTo(5f, 17f); lineTo(5f, 15f)
        lineTo(2f, 15f); lineTo(2f, 9f); lineTo(5f, 9f); lineTo(5f, 7f); lineTo(3f, 7f)
        lineTo(3f, 5f); lineTo(5f, 3f); lineTo(7f, 3f); lineTo(7f, 5f); lineTo(9f, 5f); close()
        // inner hole cutout using even-odd via separate subpath not needed if drawn with background or path
        moveTo(9f, 9f); lineTo(9f, 15f); lineTo(15f, 15f); lineTo(15f, 9f); close()
      }
    }
  }

  val Sort: ImageVector by lazy {
    pixelIcon("Sort") {
      path(fill = SolidColor(Color.White)) {
        moveTo(4f, 5f); lineTo(14f, 5f); lineTo(14f, 7f); lineTo(4f, 7f); close()
        moveTo(4f, 10f); lineTo(11f, 10f); lineTo(11f, 12f); lineTo(4f, 12f); close()
        moveTo(4f, 15f); lineTo(8f, 15f); lineTo(8f, 17f); lineTo(4f, 17f); close()
        moveTo(16f, 5f); lineTo(18f, 5f); lineTo(18f, 16f); lineTo(21f, 16f); lineTo(21f, 18f)
        lineTo(19f, 18f); lineTo(19f, 20f); lineTo(17f, 20f); lineTo(17f, 18f); lineTo(13f, 18f)
        lineTo(13f, 16f); lineTo(16f, 16f); close()
      }
    }
  }

  val FilterFunnel: ImageVector by lazy {
    pixelIcon("FilterFunnel") {
      path(fill = SolidColor(Color.White)) {
        moveTo(3f, 4f); lineTo(21f, 4f); lineTo(21f, 7f); lineTo(19f, 7f); lineTo(19f, 9f)
        lineTo(17f, 9f); lineTo(17f, 11f); lineTo(15f, 11f); lineTo(15f, 19f); lineTo(13f, 19f)
        lineTo(13f, 21f); lineTo(9f, 21f); lineTo(9f, 11f); lineTo(7f, 11f); lineTo(7f, 9f)
        lineTo(5f, 9f); lineTo(5f, 7f); lineTo(3f, 7f); close()
        moveTo(6f, 6f); lineTo(6f, 7f); lineTo(8f, 7f); lineTo(8f, 9f); lineTo(11f, 9f)
        lineTo(11f, 18f); lineTo(13f, 18f); lineTo(13f, 9f); lineTo(16f, 9f); lineTo(16f, 7f)
        lineTo(18f, 7f); lineTo(18f, 6f); close()
      }
    }
  }

  val Link: ImageVector by lazy {
    pixelIcon("Link") {
      path(fill = SolidColor(Color.White)) {
        moveTo(4f, 7f); lineTo(10f, 7f); lineTo(10f, 9f); lineTo(5f, 9f); lineTo(5f, 15f)
        lineTo(10f, 15f); lineTo(10f, 17f); lineTo(4f, 17f); lineTo(4f, 15f); lineTo(2f, 15f)
        lineTo(2f, 9f); lineTo(4f, 9f); close()
        moveTo(14f, 7f); lineTo(20f, 7f); lineTo(20f, 9f); lineTo(22f, 9f); lineTo(22f, 15f)
        lineTo(20f, 15f); lineTo(20f, 17f); lineTo(14f, 17f); lineTo(14f, 15f); lineTo(19f, 15f)
        lineTo(19f, 9f); lineTo(14f, 9f); close()
        moveTo(8f, 11f); lineTo(16f, 11f); lineTo(16f, 13f); lineTo(8f, 13f); close()
      }
    }
  }

  val TorrentFile: ImageVector by lazy {
    pixelIcon("TorrentFile") {
      path(fill = SolidColor(Color.White)) {
        moveTo(4f, 2f); lineTo(14f, 2f); lineTo(14f, 4f); lineTo(6f, 4f); lineTo(6f, 20f)
        lineTo(18f, 20f); lineTo(18f, 8f); lineTo(20f, 8f); lineTo(20f, 22f); lineTo(4f, 22f); close()
        moveTo(14f, 2f); lineTo(16f, 2f); lineTo(16f, 6f); lineTo(20f, 6f); lineTo(20f, 8f)
        lineTo(14f, 8f); close()
      }
    }
  }

  val Bookmark: ImageVector by lazy {
    pixelIcon("Bookmark") {
      path(fill = SolidColor(Color.White)) {
        moveTo(6f, 3f); lineTo(18f, 3f); lineTo(18f, 21f); lineTo(16f, 21f); lineTo(16f, 19f)
        lineTo(14f, 19f); lineTo(14f, 17f); lineTo(10f, 17f); lineTo(10f, 19f); lineTo(8f, 19f)
        lineTo(8f, 21f); lineTo(6f, 21f); close()
        moveTo(8f, 5f); lineTo(8f, 17f); lineTo(10f, 17f); lineTo(10f, 15f); lineTo(14f, 15f)
        lineTo(14f, 17f); lineTo(16f, 17f); lineTo(16f, 5f); close()
      }
    }
  }

  val MorePixels: ImageVector by lazy {
    pixelIcon("MorePixels") {
      path(fill = SolidColor(Color.White)) {
        // Crisp 3 stacked pixel diamonds matching Screenshot 1 top-right icon
        moveTo(11f, 4f); lineTo(13f, 4f); lineTo(13f, 7f); lineTo(11f, 7f); close()
        moveTo(10f, 5f); lineTo(14f, 5f); lineTo(14f, 6f); lineTo(10f, 6f); close()
        moveTo(11f, 10.5f); lineTo(13f, 10.5f); lineTo(13f, 13.5f); lineTo(11f, 13.5f); close()
        moveTo(10f, 11.5f); lineTo(14f, 11.5f); lineTo(14f, 12.5f); lineTo(10f, 12.5f); close()
        moveTo(11f, 17f); lineTo(13f, 17f); lineTo(13f, 20f); lineTo(11f, 20f); close()
        moveTo(10f, 18f); lineTo(14f, 18f); lineTo(14f, 19f); lineTo(10f, 19f); close()
      }
    }
  }

  val Shield: ImageVector by lazy {
    pixelIcon("Shield") {
      path(fill = SolidColor(Color.White)) {
        moveTo(4f, 3f); lineTo(20f, 3f); lineTo(20f, 13f); lineTo(18f, 13f); lineTo(18f, 16f)
        lineTo(16f, 16f); lineTo(16f, 19f); lineTo(13f, 19f); lineTo(13f, 21f); lineTo(11f, 21f)
        lineTo(11f, 19f); lineTo(8f, 19f); lineTo(8f, 16f); lineTo(6f, 16f); lineTo(6f, 13f)
        lineTo(4f, 13f); close()
        moveTo(6f, 5f); lineTo(6f, 12f); lineTo(8f, 12f); lineTo(8f, 15f); lineTo(10f, 15f)
        lineTo(10f, 17f); lineTo(14f, 17f); lineTo(14f, 15f); lineTo(16f, 15f); lineTo(16f, 12f)
        lineTo(18f, 12f); lineTo(18f, 5f); close()
      }
    }
  }

  val WarningDiamond: ImageVector by lazy {
    pixelIcon("WarningDiamond") {
      path(fill = SolidColor(Color.White)) {
        moveTo(10f, 2f); lineTo(14f, 2f); lineTo(14f, 4f); lineTo(17f, 4f); lineTo(17f, 7f)
        lineTo(20f, 7f); lineTo(20f, 10f); lineTo(22f, 10f); lineTo(22f, 14f); lineTo(20f, 14f)
        lineTo(20f, 17f); lineTo(17f, 17f); lineTo(17f, 20f); lineTo(14f, 20f); lineTo(14f, 22f)
        lineTo(10f, 22f); lineTo(10f, 20f); lineTo(7f, 20f); lineTo(7f, 17f); lineTo(4f, 17f)
        lineTo(4f, 14f); lineTo(2f, 14f); lineTo(2f, 10f); lineTo(4f, 10f); lineTo(4f, 7f)
        lineTo(7f, 7f); lineTo(7f, 4f); lineTo(10f, 4f); close()
        moveTo(11f, 7f); lineTo(11f, 13f); lineTo(13f, 13f); lineTo(13f, 7f); close()
        moveTo(11f, 15f); lineTo(11f, 17f); lineTo(13f, 17f); lineTo(13f, 15f); close()
      }
    }
  }

  val DownloadArrow: ImageVector by lazy {
    pixelIcon("DownloadArrow") {
      path(fill = SolidColor(Color.White)) {
        // Pixel downward arrow shaft & head
        moveTo(11f, 3f); lineTo(13f, 3f); lineTo(13f, 12f); lineTo(17f, 12f); lineTo(17f, 14f)
        lineTo(15f, 14f); lineTo(15f, 16f); lineTo(13f, 16f); lineTo(13f, 18f); lineTo(11f, 18f)
        lineTo(11f, 16f); lineTo(9f, 16f); lineTo(9f, 14f); lineTo(7f, 14f); lineTo(7f, 12f)
        lineTo(11f, 12f); close()
        // Tray base
        moveTo(4f, 17f); lineTo(6f, 17f); lineTo(6f, 19f); lineTo(18f, 19f); lineTo(18f, 17f)
        lineTo(20f, 17f); lineTo(20f, 21f); lineTo(4f, 21f); close()
      }
    }
  }
}

/**
 * Custom UDM aerodynamic speed-rail logo matching the Maglev header mark in Screenshot 3,
 * rendered with crisp neon lime and cyan accents.
 */
@Composable
fun UdmBrandLogo(
  accentColor: Color,
  secondaryColor: Color,
  modifier: Modifier = Modifier,
  width: Dp = 36.dp,
  height: Dp = 20.dp
) {
  Canvas(modifier = modifier.size(width = width, height = height)) {
    val w = size.width
    val h = size.height
    // Speed lines on left
    drawRect(color = secondaryColor, topLeft = Offset(0f, h * 0.18f), size = Size(w * 0.28f, h * 0.12f))
    drawRect(color = secondaryColor, topLeft = Offset(w * 0.08f, h * 0.44f), size = Size(w * 0.20f, h * 0.12f))
    drawRect(color = secondaryColor, topLeft = Offset(0f, h * 0.70f), size = Size(w * 0.24f, h * 0.12f))

    // Aerodynamic nose body
    val bodyPath = Path().apply {
      moveTo(w * 0.28f, h * 0.16f)
      lineTo(w * 0.76f, h * 0.16f)
      lineTo(w * 0.98f, h * 0.56f)
      lineTo(w * 0.92f, h * 0.84f)
      lineTo(w * 0.28f, h * 0.84f)
      close()
    }
    drawPath(bodyPath, color = accentColor)

    // Windshield slit
    val slitPath = Path().apply {
      moveTo(w * 0.62f, h * 0.28f)
      lineTo(w * 0.78f, h * 0.28f)
      lineTo(w * 0.88f, h * 0.48f)
      lineTo(w * 0.68f, h * 0.48f)
      close()
    }
    drawPath(slitPath, color = Color(0xFF05070A))
    // Lower rail
    drawRect(color = secondaryColor, topLeft = Offset(w * 0.28f, h * 0.90f), size = Size(w * 0.66f, h * 0.10f))
  }
}
