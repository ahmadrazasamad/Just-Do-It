package com.justdoit.app.widget

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.text.format.DateFormat
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider as DayNight
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.justdoit.app.AppLinks
import com.justdoit.app.R
import com.justdoit.app.data.TaskRepository
import com.justdoit.app.data.TimeSource
import com.justdoit.app.data.settings.ThemeChoice
import com.justdoit.app.data.settings.ThemeSetting
import com.justdoit.app.ui.common.DueFormat
import com.justdoit.app.ui.common.number
import com.justdoit.app.ui.theme.BlueOnDark
import com.justdoit.app.ui.theme.BlueOnLight
import com.justdoit.app.ui.theme.BrandCoral
import com.justdoit.app.ui.theme.BrandNavy
import com.justdoit.app.ui.theme.BrandOffWhite
import com.justdoit.app.ui.theme.BrandSlate
import com.justdoit.app.ui.theme.CoralOnLight
import com.justdoit.app.ui.theme.NavySurface
import com.justdoit.app.ui.theme.SlateOnDark
import com.justdoit.app.ui.theme.TextOnDark
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.LocalDateTime

/**
 * The home-screen widget: All Tasks as one plain list (by due date and time), each task with
 * its title and due date and time. Tapping a task opens it in the app, the title opens All
 * Tasks, and "+" opens the app with quick add. Tasks can't be changed from the widget.
 *
 * The widget watches the tasks and the Light/Dark choice while it's on screen, so an added,
 * renamed, completed or deleted task shows (or leaves) at once. When a task's due time comes,
 * its reminder alarm calls [WidgetRefresh.clockTick], which redraws the widget so the task's
 * date turns coral (overdue).
 */
class TasksWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Exact

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun repository(): TaskRepository
        fun time(): TimeSource
        fun theme(): ThemeSetting
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val deps = EntryPointAccessors.fromApplication(context.applicationContext, Dependencies::class.java)
        val repo = deps.repository()
        val time = deps.time()
        val theme = deps.theme()
        // Only the rows it can show, plus a count of the rest.
        val first = repo.observeWidgetTasks(WidgetData.MAX_ROWS).first()
        provideContent {
            // Live: Room sends the rows again whenever a task changes.
            val tasksFlow = remember { repo.observeWidgetTasks(WidgetData.MAX_ROWS) }
            val loaded by tasksFlow.collectAsState(first)
            val (tasks, total) = loaded
            val choice by theme.choice.collectAsState()
            // Read so the widget redraws (and re-checks what's overdue) when the clock ticks.
            currentState<Preferences>()[CLOCK_TICK]
            val now = LocalDateTime.ofInstant(Instant.ofEpochMilli(time.nowMillis()), time.zone())
            val content = WidgetData.build(tasks, now, dueFormat(context), total)
            WidgetBody(context, content, WidgetPalette.of(choice))
        }
    }

    /** The picture in the phone's widget list (Android 15+): example tasks, not real ones. */
    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        val sample = WidgetContent(
            rows = listOf(
                WidgetRow(-1, "Pay the electricity bill", "Sat 12 Dec, 6:00 pm", overdue = true),
                WidgetRow(-2, "Buy milk and bread", "Sun 13 Dec, 5:30 pm"),
                WidgetRow(-3, "Call the plumber", "Sun 13 Dec, 7:00 pm"),
                WidgetRow(-4, "Upload the assignment", "Mon 14 Dec, 9:00 am"),
            ),
            total = 4,
        )
        provideContent { WidgetBody(context, sample, WidgetPalette.of(ThemeChoice.SYSTEM)) }
    }

    private fun dueFormat(context: Context): DueFormat {
        val locale = context.resources.configuration.locales[0] ?: java.util.Locale.getDefault()
        return DueFormat(DateFormat.is24HourFormat(context), locale)
    }

    companion object {
        /** Set by [WidgetRefresh.clockTick]; a new value makes the widget redraw. */
        val CLOCK_TICK = longPreferencesKey("clock_tick")
    }
}

/**
 * The widget's colours: the app's brand palette. With "System default" each colour has a day
 * and a night value and the launcher picks one; with Light or Dark chosen in the app's
 * Settings, the widget follows that choice.
 */
data class WidgetPalette(
    val background: ColorProvider,
    val card: ColorProvider,
    val text: ColorProvider,
    val secondary: ColorProvider,
    val primary: ColorProvider,
    val logo: Int,
    /** Text colours as plain colours, for the task rows' own layout: (day, night). */
    val textDay: Int,
    val textNight: Int,
    /** The due date and time: blue, like the dates in the old app's widget. */
    val dueDay: Int,
    val dueNight: Int,
    /** An overdue task's date and time: coral, as in the app. */
    val overdueDay: Int = CoralOnLight.toArgb(),
    val overdueNight: Int = BrandCoral.toArgb(),
) {
    companion object {
        /** The due dates use the app's own blues: the light theme's and the dark theme's. */
        private val dueLight = BlueOnLight
        private val dueDark = BlueOnDark

        // The "+" circle and the "N more" link use the themes' blues (readable as text).
        private val light = listOf(BrandOffWhite, Color.White, BrandNavy, BrandSlate, BlueOnLight)
        private val dark = listOf(BrandNavy, NavySurface, TextOnDark, SlateOnDark, BlueOnDark)

        fun of(choice: ThemeChoice): WidgetPalette = when (choice) {
            ThemeChoice.SYSTEM -> {
                val c = light.zip(dark) { day, night -> DayNight(day = day, night = night) }
                WidgetPalette(
                    c[0], c[1], c[2], c[3], c[4], R.drawable.logo_icon,
                    light[2].toArgb(), dark[2].toArgb(), dueLight.toArgb(), dueDark.toArgb(),
                )
            }
            ThemeChoice.LIGHT -> fixed(light, dueLight, CoralOnLight, R.drawable.widget_logo_light)
            ThemeChoice.DARK -> fixed(dark, dueDark, BrandCoral, R.drawable.widget_logo_dark)
        }

        private fun fixed(colors: List<Color>, due: Color, overdue: Color, logo: Int): WidgetPalette {
            val c = colors.map { ColorProvider(it) }
            return WidgetPalette(
                c[0], c[1], c[2], c[3], c[4], logo,
                colors[2].toArgb(), colors[2].toArgb(), due.toArgb(), due.toArgb(),
                overdue.toArgb(), overdue.toArgb(),
            )
        }
    }
}

@Composable
private fun WidgetBody(context: Context, content: WidgetContent, palette: WidgetPalette) {
    val openAllTasks = actionStartActivity(AppLinks.overdue(context))
    Column(
        GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .background(palette.background)
            .cornerRadius(20.dp)
            .padding(start = 10.dp, end = 10.dp, top = 10.dp, bottom = 4.dp),
    ) {
        Header(context, content, palette, openAllTasks)
        Spacer(GlanceModifier.height(8.dp))
        if (content.total == 0) {
            Empty(palette, openAllTasks)
        } else {
            TaskList(context, content, palette, openAllTasks)
        }
    }
}

@Composable
private fun Header(context: Context, content: WidgetContent, palette: WidgetPalette, openAllTasks: Action) {
    // At 2 cells wide there's no room for the logo next to the title and "+".
    val roomy = LocalSize.current.width >= 200.dp
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(GlanceModifier.defaultWeight().clickable(openAllTasks), verticalAlignment = Alignment.CenterVertically) {
            if (roomy) {
                Image(ImageProvider(palette.logo), contentDescription = null, modifier = GlanceModifier.size(28.dp))
                Spacer(GlanceModifier.width(10.dp))
            }
            Column(GlanceModifier.padding(start = if (roomy) 0.dp else 4.dp)) {
                Text(
                    "All Tasks",
                    style = TextStyle(color = palette.text, fontSize = 18.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1,
                )
                Text(content.summary, style = TextStyle(color = palette.secondary, fontSize = 13.sp), maxLines = 1)
            }
        }
        Box(
            GlanceModifier
                .size(40.dp)
                .background(palette.primary)
                .cornerRadius(20.dp)
                .clickable(actionStartActivity(AppLinks.quickAdd(context)))
                .semantics { contentDescription = "Add task" },
            contentAlignment = Alignment.Center,
        ) {
            // The button around it already says "Add task": the icon itself is silent, so
            // TalkBack reads it once.
            Image(ImageProvider(R.drawable.widget_add), contentDescription = null, modifier = GlanceModifier.size(24.dp))
        }
    }
}

@Composable
private fun Empty(palette: WidgetPalette, openAllTasks: Action) {
    Column(
        GlanceModifier.fillMaxSize().clickable(openAllTasks),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Nothing to do", style = TextStyle(color = palette.text, fontSize = 16.sp, fontWeight = FontWeight.Medium))
        Text("Enjoy your free time.", style = TextStyle(color = palette.secondary, fontSize = 14.sp))
    }
}

@Composable
private fun TaskList(context: Context, content: WidgetContent, palette: WidgetPalette, openAllTasks: Action) {
    LazyColumn(GlanceModifier.fillMaxSize()) {
        items(content.rows, itemId = { it.taskId }) { row ->
            Column(GlanceModifier.fillMaxWidth().padding(bottom = 6.dp)) {
                Box(
                    GlanceModifier
                        .fillMaxWidth()
                        .background(palette.card)
                        .cornerRadius(12.dp)
                        .padding(horizontal = 12.dp, vertical = 9.dp)
                        .clickable(actionStartActivity(AppLinks.openTask(context, row.taskId))),
                ) {
                    AndroidRemoteViews(rowView(context, row, palette))
                }
            }
        }
        if (content.hidden > 0) {
            item(itemId = -1L) {
                Text(
                    "${number(content.hidden)} more in the app",
                    style = TextStyle(color = palette.primary, fontSize = 14.sp, fontWeight = FontWeight.Medium),
                    modifier = GlanceModifier.fillMaxWidth().padding(start = 4.dp, top = 4.dp, bottom = 10.dp).clickable(openAllTasks),
                )
            }
        }
    }
}

/** A task's title and due date in their own layout, so a long title ends with "…". */
private fun rowView(context: Context, row: WidgetRow, palette: WidgetPalette): RemoteViews =
    RemoteViews(context.packageName, R.layout.widget_task_row).apply {
        setTextViewText(R.id.widget_task_title, row.title)
        setTextViewText(R.id.widget_task_due, row.due)
        val dueDay = if (row.overdue) palette.overdueDay else palette.dueDay
        val dueNight = if (row.overdue) palette.overdueNight else palette.dueNight
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // The launcher picks the day or night colour, like Glance's own colours.
            setColorInt(R.id.widget_task_title, "setTextColor", palette.textDay, palette.textNight)
            setColorInt(R.id.widget_task_due, "setTextColor", dueDay, dueNight)
        } else {
            val night = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
            setTextColor(R.id.widget_task_title, if (night) palette.textNight else palette.textDay)
            setTextColor(R.id.widget_task_due, if (night) dueNight else dueDay)
        }
    }
