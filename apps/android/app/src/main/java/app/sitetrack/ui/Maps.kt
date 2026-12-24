package app.sitetrack.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Polygon
import java.io.File

// OpenStreetMap through osmdroid: free, no key, no billing account. The map credit is shown on every map.

fun newMap(context: Context): MapView {
    val config = Configuration.getInstance()
    config.setUserAgentValue(context.packageName)
    config.setOsmdroidBasePath(File(context.cacheDir, "osmdroid"))
    config.setOsmdroidTileCache(File(context.cacheDir, "osmdroid/tiles"))
    val map = MapView(context)
    map.setTileSource(TileSourceFactory.MAPNIK)
    map.setMultiTouchControls(true)
    map.zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
    map.controller.setZoom(16.5)
    return map
}

/** The allowed area around a site. */
fun circleOverlay(map: MapView, centre: GeoPoint, radiusM: Int): Polygon {
    val area = Polygon(map)
    area.setPoints(Polygon.pointsAsCircle(centre, radiusM.toDouble()))
    area.fillPaint.color = 0x2614A35A
    area.outlinePaint.color = 0xFF14A35A.toInt()
    area.outlinePaint.strokeWidth = 4f
    return area
}

/** A round map marker with a person's initials. */
fun initialsMarker(context: Context, initials: String): BitmapDrawable {
    val size = (44 * context.resources.displayMetrics.density).toInt()
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val r = size / 2f
    paint.color = 0xFFFFFFFF.toInt()
    canvas.drawCircle(r, r, r, paint)
    paint.color = 0xFF4A4DF0.toInt()
    canvas.drawCircle(r, r, r * 0.86f, paint)
    paint.color = 0xFFFFFFFF.toInt()
    paint.textAlign = Paint.Align.CENTER
    paint.textSize = r * 0.75f
    paint.typeface = Typeface.DEFAULT_BOLD
    canvas.drawText(initials, r, r + paint.textSize * 0.35f, paint)
    return BitmapDrawable(context.resources, bitmap)
}
