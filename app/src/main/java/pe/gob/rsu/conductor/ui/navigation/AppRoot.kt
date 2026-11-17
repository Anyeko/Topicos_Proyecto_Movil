package pe.gob.rsu.conductor.ui.navigation

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import kotlinx.coroutines.launch
import pe.gob.rsu.conductor.RsuApp
import pe.gob.rsu.conductor.data.model.Account
import pe.gob.rsu.conductor.data.model.Role
import pe.gob.rsu.conductor.location.TrackingService
import pe.gob.rsu.conductor.ui.citizen.CitizenHistoryScreen
import pe.gob.rsu.conductor.ui.citizen.CitizenProgramDetailScreen
import pe.gob.rsu.conductor.ui.citizen.CitizenProgramsScreen
import pe.gob.rsu.conductor.ui.citizen.KEY_ZONE_ID
import pe.gob.rsu.conductor.ui.citizen.KEY_ZONE_NAME
import pe.gob.rsu.conductor.ui.citizen.PickerMode
import pe.gob.rsu.conductor.ui.citizen.RateScreen
import pe.gob.rsu.conductor.ui.citizen.RegisterScreen
import pe.gob.rsu.conductor.ui.citizen.ZonePickerScreen
import pe.gob.rsu.conductor.ui.components.BottomNavBar
import pe.gob.rsu.conductor.ui.components.LocalSnackbar
import pe.gob.rsu.conductor.ui.components.NavTab
import pe.gob.rsu.conductor.ui.follow.FollowKind
import pe.gob.rsu.conductor.ui.follow.FollowScreen
import pe.gob.rsu.conductor.ui.history.HistoryScreen
import pe.gob.rsu.conductor.ui.history.TourDetailScreen
import pe.gob.rsu.conductor.ui.history.TourMapScreen
import pe.gob.rsu.conductor.ui.home.HomeScreen
import pe.gob.rsu.conductor.ui.login.LoginScreen
import pe.gob.rsu.conductor.ui.profile.ProfileScreen
import pe.gob.rsu.conductor.ui.programs.ProgramsScreen
import pe.gob.rsu.conductor.ui.theme.RsuColors
import pe.gob.rsu.conductor.ui.tour.FinishScreen
import pe.gob.rsu.conductor.ui.tour.TourScreen

object Routes {
    const val LOGIN = "login"

    // Personal de calle: el conductor (que además registra el recorrido) y el ayudante (que solo consulta).
    const val HOME = "home"
    const val PROGRAMS = "programs"
    const val HISTORY = "history"
    const val PROFILE = "profile"
    const val TOUR = "tour"
    const val FINISH = "finish"
    const val DETAIL = "tour/{id}"
    const val MAP = "tour/{id}/map"
    const val STAFF_FOLLOW = "staff/follow/{id}"

    // Ciudadano.
    const val REGISTER = "register"
    const val ZONE_PICKER = "zone/{mode}?zoneId={zoneId}"
    const val C_HOME = "citizen/programs"
    const val C_HISTORY = "citizen/history"
    const val C_PROFILE = "citizen/profile"
    const val C_PROGRAM = "citizen/program/{id}"
    const val C_FOLLOW = "citizen/follow/{id}"
    const val C_RATE = "citizen/rate/{id}"

    fun detail(id: Long) = "tour/$id"
    fun map(id: Long) = "tour/$id/map"
    fun staffFollow(id: Long) = "staff/follow/$id"
    fun zonePicker(mode: PickerMode, zoneId: Long? = null) = "zone/${mode.name.lowercase()}?zoneId=${zoneId ?: -1}"
    fun cProgram(id: Long) = "citizen/program/$id"
    fun cFollow(id: Long) = "citizen/follow/$id"
    fun cRate(id: Long) = "citizen/rate/$id"

    /** La primera pantalla de cada tipo de cuenta. */
    fun startOf(role: Role?): String = when (role) {
        null -> LOGIN
        Role.CITIZEN -> C_HOME
        else -> HOME
    }
}

private val STAFF_TABS = listOf(
    NavTab(Routes.HOME, "Hoy", Icons.Rounded.Home),
    NavTab(Routes.PROGRAMS, "Programaciones", Icons.Rounded.CalendarMonth),
    NavTab(Routes.HISTORY, "Historial", Icons.Rounded.History),
    NavTab(Routes.PROFILE, "Perfil", Icons.Rounded.Person),
)

private val CITIZEN_TABS = listOf(
    NavTab(Routes.C_HOME, "Mi zona", Icons.Rounded.CalendarMonth),
    NavTab(Routes.C_HISTORY, "Historial", Icons.Rounded.History),
    NavTab(Routes.C_PROFILE, "Perfil", Icons.Rounded.Person),
)

/** Las pestañas que se ven según la pantalla en la que está la persona (ninguna en el ingreso, el registro y las pantallas de detalle). */
private fun tabsFor(route: String?): List<NavTab>? = when {
    STAFF_TABS.any { it.route == route } -> STAFF_TABS
    CITIZEN_TABS.any { it.route == route } -> CITIZEN_TABS
    else -> null
}

private fun NavHostController.goTab(route: String, start: String) = navigate(route) {
    popUpTo(start) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

@Composable
fun AppRoot() {
    val context = LocalContext.current
    val container = (context.applicationContext as RsuApp).container
    val nav = rememberNavController()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val tabs = tabsFor(route)

    // Si el sistema rechaza el token, se vuelve al ingreso.
    LaunchedEffect(Unit) {
        container.sessionExpired.collect {
            container.session.clear()
            TrackingService.stop(context)
            container.tracking.end()
            nav.navigate(Routes.LOGIN) { popUpTo(0) }
            snackbar.showSnackbar("Su sesión terminó. Ingrese de nuevo.")
        }
    }

    CompositionLocalProvider(LocalSnackbar provides snackbar) {
        Scaffold(
            containerColor = RsuColors.Bg,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                if (tabs != null) BottomNavBar(tabs, route) { nav.goTab(it, tabs.first().route) }
            },
        ) { padding ->
            NavHost(
                navController = nav,
                startDestination = Routes.startOf(container.session.role),
                modifier = Modifier.padding(padding),
            ) {
                composable(Routes.LOGIN) {
                    LoginScreen(
                        onLoggedIn = { account: Account ->
                            // Cada tipo de cuenta abre su navegación; un vecino sin zona (la municipalidad eliminó la suya) elige una primero.
                            val noZone = account.role == Role.CITIZEN && account.citizen?.zone == null
                            nav.navigate(Routes.startOf(account.role)) { popUpTo(Routes.LOGIN) { inclusive = true } }
                            if (noZone) nav.navigate(Routes.zonePicker(PickerMode.CHANGE))
                        },
                        onRegister = { nav.navigate(Routes.REGISTER) },
                    )
                }

                // ---- Personal de calle (conductor y ayudante) --------------------------------------------------------------
                composable(Routes.HOME) {
                    HomeScreen(
                        onOpenTour = { nav.navigate(Routes.TOUR) { launchSingleTop = true } },
                        onOpenTourDetail = { nav.navigate(Routes.detail(it)) },
                        onGoPrograms = { nav.goTab(Routes.PROGRAMS, Routes.HOME) },
                        assistant = container.session.role == Role.ASSISTANT,
                        onFollow = { nav.navigate(Routes.staffFollow(it)) },
                    )
                }
                composable(Routes.PROGRAMS) { ProgramsScreen(onGoToday = { nav.goTab(Routes.HOME, Routes.HOME) }) }
                composable(Routes.HISTORY) { HistoryScreen(onOpenTour = { nav.navigate(Routes.detail(it)) }) }
                composable(Routes.PROFILE) {
                    ProfileScreen(onLoggedOut = { nav.navigate(Routes.LOGIN) { popUpTo(0) } })
                }
                composable(Routes.TOUR) {
                    TourScreen(onStop = { nav.navigate(Routes.FINISH) }, onGone = { nav.popBackStack() })
                }
                composable(Routes.FINISH) {
                    FinishScreen(
                        onBack = { nav.popBackStack() },
                        onDone = {
                            nav.navigate(Routes.HOME) { popUpTo(Routes.HOME) { inclusive = true } }
                            scope.launch { snackbar.showSnackbar("Recorrido finalizado correctamente") }
                        },
                    )
                }
                composable(Routes.DETAIL, arguments = listOf(navArgument("id") { type = NavType.LongType })) { e ->
                    val id = e.arguments?.getLong("id") ?: 0L
                    TourDetailScreen(id, onBack = { nav.popBackStack() }, onOpenMap = { nav.navigate(Routes.map(id)) })
                }
                composable(Routes.MAP, arguments = listOf(navArgument("id") { type = NavType.LongType })) { e ->
                    TourMapScreen(e.arguments?.getLong("id") ?: 0L, onBack = { nav.popBackStack() })
                }
                // El ayudante sigue en vivo el recorrido de su cuadrilla (solo mira).
                composable(Routes.STAFF_FOLLOW, arguments = listOf(navArgument("id") { type = NavType.LongType })) { e ->
                    FollowScreen(e.arguments?.getLong("id") ?: 0L, FollowKind.STAFF, onBack = { nav.popBackStack() }, onRate = {})
                }

                // ---- Ciudadano ---------------------------------------------------------------------------------------------
                composable(Routes.REGISTER) { e ->
                    RegisterScreen(
                        savedState = e.savedStateHandle,
                        onBack = { nav.popBackStack() },
                        onPickZone = { zoneId -> nav.navigate(Routes.zonePicker(PickerMode.REGISTER, zoneId)) },
                        onRegistered = { nav.navigate(Routes.C_HOME) { popUpTo(Routes.LOGIN) { inclusive = true } } },
                    )
                }
                composable(
                    Routes.ZONE_PICKER,
                    arguments = listOf(
                        navArgument("mode") { type = NavType.StringType },
                        navArgument("zoneId") { type = NavType.LongType; defaultValue = -1L },
                    ),
                ) { e ->
                    val mode = if (e.arguments?.getString("mode") == "register") PickerMode.REGISTER else PickerMode.CHANGE
                    val zoneId = e.arguments?.getLong("zoneId")?.takeIf { it > 0 }
                    ZonePickerScreen(
                        mode = mode, initialZoneId = zoneId,
                        onBack = { nav.popBackStack() },
                        onPicked = { zone ->
                            if (mode == PickerMode.REGISTER) {
                                // La pantalla del registro recoge la zona elegida.
                                nav.previousBackStackEntry?.savedStateHandle?.set(KEY_ZONE_ID, zone.id)
                                nav.previousBackStackEntry?.savedStateHandle?.set(KEY_ZONE_NAME, zone.name)
                                nav.popBackStack()
                            } else {
                                nav.popBackStack()
                                scope.launch { snackbar.showSnackbar("Su zona ahora es ${zone.name}.") }
                            }
                        },
                    )
                }
                composable(Routes.C_HOME) {
                    CitizenProgramsScreen(
                        onOpen = { nav.navigate(Routes.cProgram(it)) },
                        onChangeZone = { nav.navigate(Routes.zonePicker(PickerMode.CHANGE)) },
                    )
                }
                composable(Routes.C_HISTORY) { CitizenHistoryScreen(onOpen = { nav.navigate(Routes.cFollow(it)) }) }
                composable(Routes.C_PROFILE) {
                    ProfileScreen(
                        onLoggedOut = { nav.navigate(Routes.LOGIN) { popUpTo(0) } },
                        onChangeZone = { nav.navigate(Routes.zonePicker(PickerMode.CHANGE)) },
                    )
                }
                composable(Routes.C_PROGRAM, arguments = listOf(navArgument("id") { type = NavType.LongType })) { e ->
                    CitizenProgramDetailScreen(e.arguments?.getLong("id") ?: 0L, onBack = { nav.popBackStack() }, onFollow = { nav.navigate(Routes.cFollow(it)) })
                }
                composable(Routes.C_FOLLOW, arguments = listOf(navArgument("id") { type = NavType.LongType })) { e ->
                    FollowScreen(e.arguments?.getLong("id") ?: 0L, FollowKind.CITIZEN, onBack = { nav.popBackStack() }, onRate = { nav.navigate(Routes.cRate(it)) })
                }
                composable(Routes.C_RATE, arguments = listOf(navArgument("id") { type = NavType.LongType })) { e ->
                    RateScreen(
                        e.arguments?.getLong("id") ?: 0L,
                        onBack = { nav.popBackStack() },
                        onDone = {
                            nav.popBackStack()
                            scope.launch { snackbar.showSnackbar("¡Gracias por su valoración!") }
                        },
                    )
                }
            }
        }
    }
}
