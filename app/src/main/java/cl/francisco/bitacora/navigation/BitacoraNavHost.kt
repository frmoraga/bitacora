package cl.francisco.bitacora.navigation

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.dialog
import androidx.navigation.navDeepLink
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cl.francisco.bitacora.R
import androidx.navigation.toRoute
import cl.francisco.bitacora.feature.attachments.PhotoViewerRoute
import cl.francisco.bitacora.feature.backup.BackupRoute
import cl.francisco.bitacora.feature.categories.CategoriesRoute
import cl.francisco.bitacora.feature.categories.CategoryFormRoute
import cl.francisco.bitacora.feature.entries.EntryDetailRoute
import cl.francisco.bitacora.feature.entries.EntryFormRoute
import cl.francisco.bitacora.feature.entries.PickItemRoute
import cl.francisco.bitacora.feature.history.HistoryRoute
import cl.francisco.bitacora.feature.items.ItemDetailRoute
import cl.francisco.bitacora.feature.items.ItemFormRoute
import cl.francisco.bitacora.feature.items.ItemsRoute
import cl.francisco.bitacora.feature.meter.MeterReadingRoute
import cl.francisco.bitacora.feature.reminders.ReminderFormRoute
import cl.francisco.bitacora.feature.settings.SettingsRoute
import cl.francisco.bitacora.feature.settings.openNotificationSettings
import cl.francisco.bitacora.feature.templates.StartingPointRoute
import cl.francisco.bitacora.feature.templates.TemplatePickerRoute
import cl.francisco.bitacora.feature.tasks.TaskFormRoute
import cl.francisco.bitacora.feature.upcoming.UpcomingNavigation
import cl.francisco.bitacora.feature.upcoming.UpcomingRoute

/** App shell: bottom bar with the three tabs and the navigation graph. */
@Composable
fun BitacoraNavHost(
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController(),
) {
    val context = LocalContext.current
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val currentTab = TopLevelTab.entries.firstOrNull { tab ->
        currentDestination?.hierarchy?.any { it.hasRoute(tab.route) } == true
    }

    Scaffold(
        modifier = modifier,
        // Each screen draws its own top bar and handles the status bar inset.
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (currentTab != null) {
                NavigationBar {
                    TopLevelTab.entries.forEach { tab ->
                        NavigationBarItem(
                            selected = tab == currentTab,
                            onClick = { navController.navigateToTab(tab) },
                            icon = { TabIcon(tab) },
                            label = { Text(stringResource(tab.labelRes)) },
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = UpcomingDestination,
            modifier = Modifier
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding),
        ) {
            composable<UpcomingDestination> {
                UpcomingRoute(
                    navigation = UpcomingNavigation(
                        onSearch = {
                            // The search button opens History with its search box focused (section 9).
                            navController.navigateToTab(TopLevelTab.HISTORY)
                            navController.getBackStackEntry<HistoryDestination>().savedStateHandle[KEY_FOCUS_SEARCH] = true
                        },
                        onOpenSettings = { navController.navigate(SettingsDestination) },
                        onRecord = { itemId, taskId -> navController.navigate(EntryFormDestination(itemId, taskId = taskId)) },
                        onOpenItem = { itemId -> navController.navigate(ItemDetailDestination(itemId)) },
                        onEditReminder = { itemId, reminderId ->
                            navController.navigate(ReminderFormDestination(itemId, reminderId = reminderId))
                        },
                        onPickItemToRecord = { navController.navigate(PickItemDestination) },
                        onAddItem = { navController.navigate(ItemFormDestination()) },
                        onUseTemplate = { navController.navigate(TemplatePickerDestination()) },
                        onExportBackup = { navController.navigate(BackupDestination(export = true)) },
                        onOpenNotificationSettings = { context.openNotificationSettings() },
                        onUpdateMeter = { itemId -> navController.navigate(MeterReadingDestination(itemId)) },
                    ),
                )
            }
            composable<PickItemDestination>(deepLinks = listOf(navDeepLink { uriPattern = DeepLinks.PICK_ITEM })) {
                PickItemRoute(
                    onBack = { navController.navigateUp() },
                    onPick = { itemId ->
                        navController.navigate(EntryFormDestination(itemId)) {
                            popUpTo<PickItemDestination> { inclusive = true }
                        }
                    },
                    onAddItem = { navController.navigate(ItemFormDestination()) },
                )
            }
            composable<ReminderFormDestination> {
                ReminderFormRoute(onClose = { navController.navigateUp() })
            }
            composable<ItemsDestination> {
                ItemsRoute(
                    onOpenSettings = { navController.navigate(SettingsDestination) },
                    onOpenItem = { itemId -> navController.navigate(ItemDetailDestination(itemId)) },
                    onNewItem = { categoryId -> navController.navigate(TemplatePickerDestination(categoryId)) },
                    onAddItem = { navController.navigate(ItemFormDestination()) },
                )
            }
            composable<TemplatePickerDestination> {
                TemplatePickerRoute(
                    onBack = { navController.navigateUp() },
                    onBlank = { categoryId -> navController.navigate(ItemFormDestination(categoryId = categoryId)) },
                    onTemplate = { templateId -> navController.navigate(StartingPointDestination(templateId)) },
                )
            }
            composable<StartingPointDestination> {
                StartingPointRoute(
                    onClose = { navController.navigateUp() },
                    onCreated = { itemId -> navController.openNewItem(itemId) },
                )
            }
            composable<HistoryDestination> { entry ->
                val focusSearch by entry.savedStateHandle.getStateFlow(KEY_FOCUS_SEARCH, false).collectAsStateWithLifecycle()
                HistoryRoute(
                    onOpenSettings = { navController.navigate(SettingsDestination) },
                    onOpenEntry = { entryId -> navController.navigate(EntryDetailDestination(entryId)) },
                    focusSearch = focusSearch,
                    onSearchFocused = { entry.savedStateHandle[KEY_FOCUS_SEARCH] = false },
                )
            }
            composable<SettingsDestination> {
                SettingsRoute(
                    onBack = { navController.navigateUp() },
                    onOpenBackup = { navController.navigate(BackupDestination()) },
                    onOpenCategories = { navController.navigate(CategoriesDestination) },
                )
            }
            composable<CategoriesDestination> {
                CategoriesRoute(
                    onBack = { navController.navigateUp() },
                    onEdit = { categoryId -> navController.navigate(CategoryFormDestination(categoryId)) },
                    onNew = { navController.navigate(CategoryFormDestination()) },
                )
            }
            composable<CategoryFormDestination> {
                CategoryFormRoute(onClose = { navController.navigateUp() })
            }
            composable<BackupDestination> {
                BackupRoute(onBack = { navController.navigateUp() })
            }
            composable<ItemDetailDestination>(deepLinks = listOf(navDeepLink { uriPattern = DeepLinks.ITEM_PATTERN })) {
                ItemDetailRoute(
                    onBack = { navController.navigateUp() },
                    onEditItem = { itemId -> navController.navigate(ItemFormDestination(itemId = itemId)) },
                    onNewTask = { itemId -> navController.navigate(TaskFormDestination(itemId)) },
                    onEditTask = { itemId, taskId -> navController.navigate(TaskFormDestination(itemId, taskId)) },
                    onRecord = { itemId, taskId -> navController.navigate(EntryFormDestination(itemId, taskId = taskId)) },
                    onOpenEntry = { entryId -> navController.navigate(EntryDetailDestination(entryId)) },
                    onNewReminder = { itemId -> navController.navigate(ReminderFormDestination(itemId)) },
                    onEditReminder = { itemId, reminderId ->
                        navController.navigate(ReminderFormDestination(itemId, reminderId = reminderId))
                    },
                    onUpdateMeter = { itemId -> navController.navigate(MeterReadingDestination(itemId)) },
                )
            }
            dialog<MeterReadingDestination> {
                MeterReadingRoute(onClose = { navController.navigateUp() })
            }
            composable<ItemFormDestination> { backStackEntry ->
                val categoryId = backStackEntry.toRoute<ItemFormDestination>().categoryId
                ItemFormRoute(
                    onClose = { navController.navigateUp() },
                    onSaved = { itemId, created ->
                        if (created) navController.openNewItem(itemId) else navController.navigateUp()
                    },
                    onUseTemplate = {
                        val fromPicker = navController.previousBackStackEntry?.destination?.hasRoute(TemplatePickerDestination::class) == true
                        if (fromPicker) {
                            navController.navigateUp()
                        } else {
                            navController.navigate(TemplatePickerDestination(categoryId)) {
                                popUpTo<ItemFormDestination> { inclusive = true }
                            }
                        }
                    },
                )
            }
            composable<TaskFormDestination> {
                TaskFormRoute(onClose = { navController.navigateUp() })
            }
            composable<EntryFormDestination>(deepLinks = listOf(navDeepLink { uriPattern = DeepLinks.NEW_ENTRY_PATTERN })) { backStackEntry ->
                val itemId = backStackEntry.toRoute<EntryFormDestination>().itemId
                EntryFormRoute(
                    onClose = { navController.navigateUp() },
                    onEditRepetition = { taskId -> navController.navigate(TaskFormDestination(itemId, taskId)) },
                )
            }
            composable<EntryDetailDestination> {
                EntryDetailRoute(
                    onBack = { navController.navigateUp() },
                    onEdit = { itemId, entryId -> navController.navigate(EntryFormDestination(itemId, entryId = entryId)) },
                    onOpenPhoto = { entryId, attachmentId -> navController.navigate(PhotoViewerDestination(entryId, attachmentId)) },
                )
            }
            composable<PhotoViewerDestination> {
                PhotoViewerRoute(onBack = { navController.navigateUp() })
            }
        }
    }
}

@Composable
private fun TabIcon(tab: TopLevelTab) {
    // The label next to the icon already describes it, so the icon itself is decorative.
    when (tab) {
        TopLevelTab.UPCOMING -> Icon(Icons.Filled.DateRange, contentDescription = null)
        TopLevelTab.ITEMS -> Icon(Icons.AutoMirrored.Filled.List, contentDescription = null)
        TopLevelTab.HISTORY -> Icon(painterResource(R.drawable.ic_history), contentDescription = null)
    }
}

/** Set on the History entry to focus its search box. */
private const val KEY_FOCUS_SEARCH = "focusSearch"

/** A new item opens its detail in place of the screens that created it (picker, form, starting point). */
private fun NavController.openNewItem(itemId: Long) {
    val fromPicker = runCatching { getBackStackEntry<TemplatePickerDestination>() }.isSuccess
    navigate(ItemDetailDestination(itemId)) {
        if (fromPicker) {
            popUpTo<TemplatePickerDestination> { inclusive = true }
        } else {
            popUpTo<ItemFormDestination> { inclusive = true }
        }
    }
}

/** Switches tabs keeping one copy of each tab and restoring its state. */
fun NavController.navigateToTab(tab: TopLevelTab) {
    navigate(tab.destination) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
