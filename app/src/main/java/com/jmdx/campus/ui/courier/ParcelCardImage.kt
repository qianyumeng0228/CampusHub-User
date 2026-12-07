package com.jmdx.campus.ui.courier

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.FileProvider
import com.jmdx.campus.data.courier.CourierParcel
import com.jmdx.campus.data.courier.ParcelStatus
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 把包裹卡片绘制成 1080 宽的 PNG，用于系统分享。
 *
 * 使用普通 Android View 排版而不是截屏，这样卡片比例固定、不会被手机分辨率影响。
 */
object ParcelCardImage {

    private const val WIDTH = 1080
    private const val MARGIN = 48
    private const val CARD_WIDTH = WIDTH - MARGIN * 2
    private const val CARD_PADDING = 52

    private val BLUE = Color.rgb(27, 79, 156)
    private val BLUE_DARK = Color.rgb(18, 56, 111)
    private val LIGHT_BLUE = Color.rgb(232, 238, 248)
    private val PALE_BLUE = Color.rgb(242, 247, 253)
    private val TEXT_PRIMARY = Color.rgb(26, 29, 34)
    private val TEXT_SECONDARY = Color.rgb(107, 114, 128)
    private val DIVIDER = Color.rgb(233, 236, 241)
    private val WHITE = Color.WHITE

    /**
     * 生成图片并调起分享面板。
     *
     * @param showFullPhone 卡片上的小眼睛展开时，导出的图片也显示完整号码；
     *                      默认隐藏时只显示尾号，避免随手分享泄露号码。
     */
    fun share(context: Context, parcel: CourierParcel, showFullPhone: Boolean): Boolean {
        return try {
            val card = buildCard(context, parcel, showFullPhone)
            card.measure(
                View.MeasureSpec.makeMeasureSpec(CARD_WIDTH, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            )
            val cardHeight = card.measuredHeight
            card.layout(0, 0, CARD_WIDTH, cardHeight)

            val bitmap = renderBitmap(card, cardHeight)
            val dir = File(context.cacheDir, "exports").apply { mkdirs() }
            val now = System.currentTimeMillis()
            dir.listFiles()
                ?.filter { it.isFile && now - it.lastModified() > 24L * 60 * 60 * 1000 }
                ?.forEach { it.delete() }
            val file = File(
                dir,
                "parcel-${System.currentTimeMillis()}.png"
            )
            FileOutputStream(file).use { stream ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
            }
            bitmap.recycle()

            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "包裹图片 · ${parcel.brandDisplay}")
                putExtra(Intent.EXTRA_TEXT, "CampusHub 包裹卡片 · ${parcel.brandDisplay}")
                clipData = ClipData.newRawUri("包裹图片", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(send, "导出包裹图片").apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        } catch (error: Exception) {
            Log.w("ParcelCardImage", "export failed", error)
            false
        }
    }

    private fun buildCard(
        context: Context,
        parcel: CourierParcel,
        showFullPhone: Boolean
    ): LinearLayout {
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(CARD_PADDING, CARD_PADDING, CARD_PADDING, CARD_PADDING)
            background = rounded(WHITE, 44f, DIVIDER)
        }

        add(card, headerRow(context, parcel))
        add(card, brandRow(context, parcel), top = 18)
        add(card, label(context, "快递内容", 28, TEXT_SECONDARY, letterSpacing = 0.06f), top = 34)
        add(
            card,
            body(
                context,
                parcel.contentDisplay.ifBlank { "物品信息待补充" },
                46,
                TEXT_PRIMARY,
                bold = true
            ),
            top = 8
        )
        add(card, routePanel(context, parcel), top = 28)
        add(card, pickupPanel(context, parcel), top = 18)
        add(card, metaRow(context, parcel, showFullPhone), top = 24)
        add(card, footerRow(context), top = 30)
        return card
    }

    private fun headerRow(context: Context, parcel: CourierParcel): LinearLayout {
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(
                label(context, "CAMPUSHUB · 包裹卡", 30, BLUE, bold = true, letterSpacing = 0.12f),
                rowParams(weight = 1f)
            )
            addView(
                label(context, formatTime(parcel.updatedAt), 28, TEXT_SECONDARY),
                rowParams()
            )
        }
    }

    private fun brandRow(context: Context, parcel: CourierParcel): LinearLayout {
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(
                View(context).apply {
                    background = rounded(parcel.platform.brand.toInt(), 50f)
                },
                LinearLayout.LayoutParams(dp(13), dp(13)).apply { rightMargin = dp(12) }
            )
            addView(
                label(context, parcel.brandDisplay, 58, TEXT_PRIMARY, bold = true),
                rowParams(weight = 1f).apply { rightMargin = dp(12) }
            )
            addView(statusPill(context, parcel.status), rowParams())
        }
    }

    private fun statusPill(context: Context, status: ParcelStatus): TextView {
        val (pillBackground, foreground) = when (status) {
            ParcelStatus.AWAITING -> Color.rgb(232, 238, 248) to BLUE
            ParcelStatus.TRANSIT -> Color.rgb(255, 243, 224) to Color.rgb(169, 101, 0)
            ParcelStatus.PICKED -> Color.rgb(241, 243, 245) to Color.rgb(107, 114, 128)
        }
        return label(context, statusText(status), 26, foreground, bold = true).apply {
            background = rounded(pillBackground, 100f)
            setPadding(dp(18), dp(7), dp(18), dp(7))
            gravity = Gravity.CENTER
            maxLines = 1
        }
    }

    private fun routePanel(context: Context, parcel: CourierParcel): LinearLayout {
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(PALE_BLUE, 32f)
            setPadding(dp(28), dp(24), dp(28), dp(24))
            addView(
                routeItem(
                    context,
                    "发货地",
                    parcel.originDisplay.ifBlank { "待补充" }
                )
            )
            addView(
                View(context).apply { setBackgroundColor(Color.rgb(216, 229, 246)) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1))
                    .apply { topMargin = dp(16); bottomMargin = dp(16) }
            )
            addView(
                routeItem(
                    context,
                    "收货地",
                    parcel.destinationDisplay.ifBlank { "待补充" }
                )
            )
        }
    }

    private fun routeItem(context: Context, title: String, value: String): LinearLayout {
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(label(context, title, 28, TEXT_SECONDARY, letterSpacing = 0.04f))
            addView(
                body(context, value, 40, TEXT_PRIMARY, bold = false),
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(5) }
            )
        }
    }

    private fun pickupPanel(context: Context, parcel: CourierParcel): LinearLayout {
        val hasCode = parcel.code.isNotBlank()
        val codeSize = when {
            !hasCode -> 60
            parcel.code.length > 16 -> 62
            parcel.code.length > 12 -> 76
            else -> 96
        }
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(if (hasCode) Color.rgb(237, 244, 255) else PALE_BLUE, 32f)
            setPadding(dp(28), dp(22), dp(28), dp(22))
            addView(label(context, "取件码", 28, TEXT_SECONDARY, letterSpacing = 0.04f))
            addView(
                TextView(context).apply {
                    text = parcel.code.ifBlank { "—" }
                    setTextSize(TypedValue.COMPLEX_UNIT_PX, codeSize.toFloat())
                    setTextColor(if (hasCode) BLUE else TEXT_SECONDARY)
                    typeface = Typeface.create("monospace", Typeface.BOLD)
                    includeFontPadding = false
                    letterSpacing = 0.05f
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    setPadding(0, dp(5), 0, 0)
                },
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }
    }

    private fun metaRow(context: Context, parcel: CourierParcel, showFullPhone: Boolean): LinearLayout {
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
            addView(
                metaItem(
                    context,
                    "电话",
                    when {
                        parcel.phoneNumber.isBlank() -> "未填写"
                        showFullPhone -> parcel.phoneNumber
                        else -> "尾号 ${parcel.phoneTail}"
                    }
                ),
                rowParams(weight = 1f)
                    .apply { if (parcel.mailNo.isNotBlank()) rightMargin = dp(20) }
            )
            if (parcel.mailNo.isNotBlank()) {
                addView(
                    metaItem(context, "运单号", parcel.mailNo),
                    rowParams(weight = 1f)
                )
            }
        }
    }

    private fun metaItem(context: Context, title: String, value: String): LinearLayout {
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(label(context, title, 26, TEXT_SECONDARY, letterSpacing = 0.04f))
            addView(
                body(context, value, 36, TEXT_PRIMARY, bold = false),
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(4) }
            )
        }
    }

    private fun footerRow(context: Context): LinearLayout {
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(
                View(context).apply { setBackgroundColor(DIVIDER) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1))
            )
            addView(
                LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    addView(
                        label(context, "CAMPUSHUB · 河北经贸大学校园通", 24, TEXT_SECONDARY),
                        rowParams(weight = 1f)
                    )
                    addView(
                        label(context, "导出 ${formatTime(System.currentTimeMillis())}", 24, TEXT_SECONDARY),
                        rowParams()
                    )
                },
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(20) }
            )
        }
    }

    private fun renderBitmap(card: LinearLayout, cardHeight: Int): Bitmap {
        val bitmapHeight = cardHeight + MARGIN * 2
        val bitmap = Bitmap.createBitmap(WIDTH, bitmapHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val background = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f,
                0f,
                WIDTH.toFloat(),
                bitmapHeight.toFloat(),
                intArrayOf(Color.rgb(234, 242, 254), Color.rgb(249, 251, 255)),
                null,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), bitmapHeight.toFloat(), background)

        val decoration = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(18, 27, 79, 156)
        }
        canvas.drawCircle(WIDTH - 78f, 112f, 150f, decoration)
        canvas.drawCircle(80f, bitmapHeight - 72f, 130f, decoration)

        val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(16, 18, 56, 111)
        }
        canvas.drawRoundRect(
            MARGIN.toFloat(),
            (MARGIN + 10).toFloat(),
            (WIDTH - MARGIN).toFloat(),
            (MARGIN + cardHeight + 10).toFloat(),
            46f,
            46f,
            shadow
        )

        canvas.save()
        canvas.translate(MARGIN.toFloat(), MARGIN.toFloat())
        card.draw(canvas)
        canvas.restore()
        return bitmap
    }

    private fun add(
        parent: LinearLayout,
        child: View,
        top: Int = 0,
        bottom: Int = 0
    ) {
        parent.addView(
            child,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(top)
                bottomMargin = dp(bottom)
            }
        )
    }

    private fun rowParams(weight: Float = 0f): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight)
            .takeIf { weight > 0f }
            ?: LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
    }

    private fun label(
        context: Context,
        text: String,
        size: Int,
        color: Int,
        bold: Boolean = false,
        letterSpacing: Float = 0f
    ): TextView {
        return TextView(context).apply {
            this.text = text
            setTextSize(TypedValue.COMPLEX_UNIT_PX, size.toFloat())
            setTextColor(color)
            typeface = Typeface.create("sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL)
            includeFontPadding = false
            this.letterSpacing = letterSpacing
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
    }

    private fun body(
        context: Context,
        text: String,
        size: Int,
        color: Int,
        bold: Boolean
    ): TextView {
        return TextView(context).apply {
            this.text = text
            setTextSize(TypedValue.COMPLEX_UNIT_PX, size.toFloat())
            setTextColor(color)
            typeface = Typeface.create("sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL)
            includeFontPadding = false
            setLineSpacing(0f, 1.16f)
            maxLines = Int.MAX_VALUE
        }
    }

    private fun rounded(fill: Int, radius: Float, stroke: Int? = null): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radius
            setColor(fill)
            if (stroke != null) setStroke(2, stroke)
        }
    }

    private fun dp(value: Int): Int {
        // 画布是固定 1080px，不跟随系统密度缩放，统一按 3x 视觉尺寸排版。
        return value * 3
    }

    private fun statusText(status: ParcelStatus): String = when (status) {
        ParcelStatus.AWAITING -> "待取"
        ParcelStatus.TRANSIT -> "在途"
        ParcelStatus.PICKED -> "已取"
    }

    private fun formatTime(millis: Long): String {
        if (millis <= 0) return ""
        return SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(millis))
    }
}
