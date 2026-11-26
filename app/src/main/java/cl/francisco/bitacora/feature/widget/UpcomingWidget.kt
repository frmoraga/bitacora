package cl.francisco.bitacora.feature.widget

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.components.CircleIconButton
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.material3.ColorProviders
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import cl.francisco.bitacora.MainActivity
import cl.francisco.bitacora.R
import cl.francisco.bitacora.core.ui.theme.DarkColors
import cl.francisco.bitacora.core.ui.theme.LightColors
import cl.francisco.bitacora.core.ui.widgetDueText
import cl.francisco.bitacora.core.ui.widgetLockedText
import cl.francisco.bitacora.domain.schedule.ReminderStatus
import cl.francisco.bitacora.domain.schedule.WidgetContent
import cl.francisco.bitacora.domain.schedule.WidgetRow
import cl.francisco.bitacora.navigation.DeepLinks
import dagger.hilt.android.EntryPointAccessors
import java.time.LocalDate

/**
 * Home screen widget of Upcoming (RF-33, section 9): the next three due items with their date. The
 * title opens Upcoming, a row its item and "+" Registrar. It reads the data again on every update.
 */
class UpcomingWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val loader = EntryPointAccessors.fromApplication(context.applicationContext, WidgetEntryPoint::class.java).widgetContentLoader()
        val content = loader.load()
        val today = loader.today()
        provideContent {
            // Wallpaper colors on Android 12+, like the app; its own teal palette before that.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                GlanceTheme { WidgetBody(content, today) }
            } else {
                GlanceTheme(colors = ColorProviders(light = LightColors, dark = DarkColors)) { WidgetBody(content, today) }
            }
        }
    }
}

/** What the widget draws. Stateless, so tests can render it with any content. */
@Composable
fun WidgetBody(content: WidgetContent, today: LocalDate) {
    val context = LocalContext.current
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .cornerRadius(16.dp)
            .background(GlanceTheme.colors.widgetBackground)
            .padding(12.dp),
    ) {
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = context.getString(R.string.widget_title),
                style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 16.sp, fontWeight = FontWeight.Bold),
                modifier = GlanceModifier.defaultWeight().clickable(actionStartActivity(WidgetLinks.upcoming(context))),
            )
            CircleIconButton(
                imageProvider = ImageProvider(R.drawable.ic_add),
                contentDescription = context.getString(R.string.action_record),
                onClick = actionStartActivity(WidgetLinks.record(context)),
                backgroundColor = GlanceTheme.colors.primaryContainer,
                contentColor = GlanceTheme.colors.onPrimaryContainer,
            )
        }
        Spacer(modifier = GlanceModifier.height(8.dp))
        when (content) {
            is WidgetContent.Locked -> Message(context.resources.widgetLockedText(content.overdue, content.dueToday))
            is WidgetContent.Upcoming -> if (content.rows.isEmpty()) {
                Message(context.getString(R.string.widget_nothing))
            } else {
                LazyColumn {
                    items(content.rows, itemId = { it.reminderId }) { row -> WidgetRowView(row, today) }
                }
            }
        }
    }
}

/** Emoji, task or title, and "Auto · en 12 días". A private one says only "Recordatorio privado". */
@Composable
private fun WidgetRowView(row: WidgetRow, today: LocalDate) {
    val context = LocalContext.current
    val due = context.resources.widgetDueText(row.date, row.time, today)
    Row(
        modifier = GlanceModifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clickable(actionStartActivity(WidgetLinks.item(context, row.itemId))),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = row.emoji ?: PRIVATE_EMOJI, style = TextStyle(fontSize = 20.sp))
        Spacer(modifier = GlanceModifier.width(8.dp))
        Column(modifier = GlanceModifier.defaultWeight()) {
            Text(
                text = row.title ?: context.getString(R.string.widget_private),
                style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium),
                maxLines = 1,
            )
            Text(
                text = row.itemName?.let { context.getString(R.string.format_two_parts, it, due) } ?: due,
                style = TextStyle(
                    color = if (row.status == ReminderStatus.OVERDUE) GlanceTheme.colors.error else GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 12.sp,
                ),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun Message(text: String) {
    Text(text = text, style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 14.sp))
}

private const val PRIVATE_EMOJI = "🔒"

/** Explicit intents to MainActivity, in a new task like the notifications (SPEC §8, §16). */
object WidgetLinks {
    fun upcoming(context: Context): Intent = Intent(context, MainActivity::class.java).newTask()

    fun item(context: Context, itemId: Long): Intent =
        Intent(Intent.ACTION_VIEW, DeepLinks.item(itemId), context, MainActivity::class.java).newTask()

    fun record(context: Context): Intent = Intent(Intent.ACTION_VIEW, DeepLinks.pickItem(), context, MainActivity::class.java).newTask()

    private fun Intent.newTask(): Intent = addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
}
