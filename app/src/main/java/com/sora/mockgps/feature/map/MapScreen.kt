package com.sora.mockgps.feature.map

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sora.mockgps.R
import com.sora.mockgps.BloomWalkApplication
import com.sora.mockgps.BuildConfig
import com.sora.mockgps.core.model.Coordinate
import com.sora.mockgps.monetization.ads.AdaptiveBanner
import com.sora.mockgps.monetization.ads.AdsAction
import com.sora.mockgps.monetization.ads.AdsEligibility
import com.sora.mockgps.monetization.entitlement.EntitlementSnapshot
import com.sora.mockgps.monetization.entitlement.EntitlementState
import com.sora.mockgps.monetization.ui.AboutAndPrivacyDialog
import com.sora.mockgps.monetization.ui.RemoveAdsDialog
import com.sora.mockgps.feature.favorites.domain.FavoriteLocation
import com.sora.mockgps.feature.routes.domain.SavedRouteSummary
import com.sora.mockgps.route.JoystickSpeed
import com.sora.mockgps.route.RoutePolyline
import com.sora.mockgps.route.PlannedRoute
import com.sora.mockgps.service.MockLocationForegroundService
import com.sora.mockgps.service.MockServiceState
import com.sora.mockgps.service.MockServiceErrorKind
import com.sora.mockgps.service.RouteCompleted
import com.sora.mockgps.service.RouteFailed
import com.sora.mockgps.service.RoutePaused
import com.sora.mockgps.service.RouteProgress
import com.sora.mockgps.service.RouteRunning
import com.sora.mockgps.service.RouteServiceState
import com.sora.mockgps.service.RouteStarting
import java.util.Locale
import kotlin.math.cos
import kotlin.math.log2
import com.google.android.gms.ads.MobileAds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.maplibre.compose.camera.CameraPosition
import org.maplibre.compose.camera.CameraState
import org.maplibre.compose.camera.rememberCameraState
import org.maplibre.compose.map.MaplibreMap
import org.maplibre.compose.map.MapOptions
import org.maplibre.compose.map.OrnamentOptions
import org.maplibre.compose.expressions.dsl.Feature
import org.maplibre.compose.expressions.dsl.const
import org.maplibre.compose.expressions.dsl.format
import org.maplibre.compose.expressions.dsl.offset
import org.maplibre.compose.expressions.dsl.span
import org.maplibre.compose.expressions.value.StringValue
import org.maplibre.compose.layers.CircleLayer
import org.maplibre.compose.layers.LineLayer
import org.maplibre.compose.layers.SymbolLayer
import org.maplibre.compose.sources.GeoJsonData
import org.maplibre.compose.sources.rememberGeoJsonSource
import org.maplibre.compose.style.BaseStyle
import org.maplibre.compose.util.ClickResult
import org.maplibre.spatialk.geojson.Position

private enum class DocumentOperation(val titleResource: Int) {
    Read(R.string.reading_document),
    Write(R.string.writing_document),
}

@Composable
fun MapScreen(viewModel: MapViewModel = viewModel()) {
    val context = LocalContext.current
    val writeDocumentFailed = stringResource(R.string.write_document_failed)
    val readGpxFailed = stringResource(R.string.read_gpx_failed)
    val readBackupFailed = stringResource(R.string.read_backup_failed)
    val currentLocationUnavailable = stringResource(R.string.current_location_unavailable)
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    val recentLocations by viewModel.recentLocations.collectAsStateWithLifecycle()
    val savedRoutes by viewModel.savedRoutes.collectAsStateWithLifecycle()
    val recentRoutes by viewModel.recentRoutes.collectAsStateWithLifecycle()
    val serviceState by MockLocationForegroundService.state.collectAsStateWithLifecycle()
    val routeState by MockLocationForegroundService.routeState.collectAsStateWithLifecycle()
    val cameraState = rememberMapCameraState(uiState.camera)
    val coroutineScope = rememberCoroutineScope()
    var permissionMessage by remember { mutableStateOf<String?>(null) }
    var serviceStartErrorMessage by remember { mutableStateOf<String?>(null) }
    var notificationPermissionHandled by rememberSaveable { mutableStateOf(false) }
    var pendingRouteStart by rememberSaveable { mutableStateOf(false) }
    var routeStartQueued by remember { mutableStateOf(false) }
    var pendingCurrentLocation by rememberSaveable { mutableStateOf(false) }
    var isResolvingCurrentLocation by remember { mutableStateOf(false) }
    var routeOptions by rememberSaveable(stateSaver = RouteSimulationOptionsSaver) {
        mutableStateOf(RouteSimulationOptions())
    }
    var saveFavoriteCoordinate by remember { mutableStateOf<Coordinate?>(null) }
    var showFavorites by remember { mutableStateOf(false) }
    var showSetupGuide by remember { mutableStateOf(false) }
    var renameFavorite by remember { mutableStateOf<FavoriteLocation?>(null) }
    var deleteFavorite by remember { mutableStateOf<FavoriteLocation?>(null) }
    var showRouteLibrary by remember { mutableStateOf(false) }
    var renameSavedRoute by remember { mutableStateOf<SavedRouteSummary?>(null) }
    var duplicateSavedRoute by remember { mutableStateOf<SavedRouteSummary?>(null) }
    var saveRouteName by remember { mutableStateOf(false) }
    var documentOperation by remember { mutableStateOf<DocumentOperation?>(null) }
    var documentJob by remember { mutableStateOf<Job?>(null) }
    var pendingRecentRoute by remember { mutableStateOf(false) }
    var selectingRouteWaypoint by rememberSaveable { mutableStateOf(false) }
    var showAutoJourney by rememberSaveable { mutableStateOf(false) }
    var showShapeRoute by rememberSaveable { mutableStateOf(false) }
    var showLandmarks by rememberSaveable { mutableStateOf(true) }
    var confirmClearFavorites by remember { mutableStateOf(false) }
    var confirmClearRecentLocations by remember { mutableStateOf(false) }
    var confirmClearRecents by remember { mutableStateOf(false) }
    var joystickSpeed by rememberSaveable { mutableStateOf(JoystickSpeed.Walk) }
    var joystickMagnitude by rememberSaveable { mutableFloatStateOf(0f) }
    var lastJoystickBearing by rememberSaveable { mutableFloatStateOf(0f) }
    var joystickMode by rememberSaveable { mutableStateOf(false) }
    var showRemoveAds by remember { mutableStateOf(false) }
    var showAboutPrivacy by remember { mutableStateOf(false) }
    val monetization = (context.applicationContext as? BloomWalkApplication)?.monetization
    val emptyEntitlement = remember { MutableStateFlow(EntitlementSnapshot()) }
    val emptyConsent = remember { MutableStateFlow(com.sora.mockgps.monetization.consent.ConsentSnapshot()) }
    val entitlement by (monetization?.entitlementRepository?.state ?: emptyEntitlement)
        .collectAsStateWithLifecycle()
    val consent by (monetization?.consentRepository?.snapshot ?: emptyConsent)
        .collectAsStateWithLifecycle()
    var adsInitialized by remember { mutableStateOf(false) }
    var bannerLoadToken by remember { mutableStateOf(0) }

    fun runDocumentOperation(
        operation: DocumentOperation,
        failureMessage: String,
        execute: suspend () -> Unit,
    ) {
        if (documentOperation != null) return
        documentOperation = operation
        documentJob = coroutineScope.launch {
            try {
                execute()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                Toast.makeText(context, failureMessage, Toast.LENGTH_LONG).show()
            } finally {
                documentOperation = null
                documentJob = null
            }
        }
    }

    val createRouteFileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        val export = viewModel.pendingRouteExport
        viewModel.pendingRouteExport = null
        if (uri != null) {
            runDocumentOperation(DocumentOperation.Write, writeDocumentFailed) {
                checkNotNull(export)
                context.writeText(uri, export.content)
            }
        }
    }
    val importGpxLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { selected ->
            runDocumentOperation(DocumentOperation.Read, readGpxFailed) {
                viewModel.importGpx(context.readText(selected))
            }
        }
    }
    val importBackupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { selected ->
            runDocumentOperation(DocumentOperation.Read, readBackupFailed) {
                viewModel.restoreRouteBackup(context.readText(selected))
            }
        }
    }
    val importFavoritesBackupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { selected ->
            runDocumentOperation(DocumentOperation.Read, readBackupFailed) {
                viewModel.restoreFavoritesBackup(context.readText(selected))
            }
        }
    }

    val locationPermissionRequired = stringResource(R.string.location_permission_required)
    val notificationPermissionDenied = stringResource(R.string.notification_permission_denied)
    val serviceStartNotAllowed = stringResource(R.string.foreground_service_start_not_allowed)
    val serviceStartSecurityFailed = stringResource(R.string.foreground_service_security_failed)
    val serviceStartFailed = stringResource(R.string.foreground_service_start_failed)
    val developerOptionsUnavailable = stringResource(R.string.developer_options_unavailable)
    val batterySettingsUnavailable = stringResource(R.string.battery_settings_unavailable)
    fun openDeveloperOptions() {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
        }.onFailure { permissionMessage = developerOptionsUnavailable }
    }
    fun openBatterySettings() {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }.onFailure { permissionMessage = batterySettingsUnavailable }
    }

    LaunchedEffect(uiState.settingsReady, uiState.setupGuideDismissed) {
        if (uiState.settingsReady && !uiState.setupGuideDismissed) {
            showSetupGuide = true
        }
    }
    fun resolveCurrentLocation(onResolved: (Coordinate) -> Unit) {
        if (!context.hasLocationPermission()) {
            permissionMessage = locationPermissionRequired
            return
        }
        permissionMessage = null
        isResolvingCurrentLocation = true
        coroutineScope.launch {
            val coordinate = try {
                runCatching { context.resolveCurrentCoordinate() }.getOrNull()
            } finally {
                isResolvingCurrentLocation = false
            }
            if (coordinate == null) {
                permissionMessage = currentLocationUnavailable
            } else {
                onResolved(coordinate)
            }
        }
    }
    fun applyServiceStartOutcome(outcome: ForegroundServiceStartOutcome) {
        serviceStartErrorMessage = when (outcome) {
            ForegroundServiceStartOutcome.Started -> null
            is ForegroundServiceStartOutcome.NotAllowed -> serviceStartNotAllowed
            is ForegroundServiceStartOutcome.SecurityOrSetup -> serviceStartSecurityFailed
            is ForegroundServiceStartOutcome.Failed -> serviceStartFailed
        }
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        val shouldStartRoute = pendingRouteStart
        val shouldUseCurrentLocation = pendingCurrentLocation
        pendingRouteStart = false
        pendingCurrentLocation = false
        notificationPermissionHandled = true
        if (!context.hasLocationPermission()) {
            permissionMessage = locationPermissionRequired
        } else {
            permissionMessage = if (
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                !context.isGranted(Manifest.permission.POST_NOTIFICATIONS)
            ) notificationPermissionDenied else null
            if (shouldUseCurrentLocation) {
                resolveCurrentLocation { coordinate ->
                    viewModel.selectCoordinate(coordinate)
                    coroutineScope.launch {
                        cameraState.animateTo(cameraState.position.copy(target = coordinate.toPosition()))
                    }
                }
            } else if (!shouldStartRoute) {
                serviceStartErrorMessage = null
                applyServiceStartOutcome(context.startMockService(
                    uiState.pendingCoordinate, uiState.updateIntervalMillis, uiState.accuracyMeters,
                ))
            } else {
                val route = uiState.plannedRoute?.points
                if (route == null) {
                    serviceStartErrorMessage = serviceStartFailed
                } else {
                    pendingRecentRoute = true
                    serviceStartErrorMessage = null
                    val outcome = context.startRouteService(
                        route,
                        routeOptions,
                        uiState.updateIntervalMillis,
                        uiState.accuracyMeters,
                    )
                    if (outcome != ForegroundServiceStartOutcome.Started) {
                        pendingRecentRoute = false
                    }
                    applyServiceStartOutcome(outcome)
                }
            }
        }
    }

    val isRouteStarting = routeState is RouteStarting
    val isRouteRunning = routeState is RouteRunning
    val isRoutePaused = routeState is RoutePaused
    val isRouteSession = isRouteStarting || isRouteRunning || isRoutePaused
    val isStarting = serviceState is MockServiceState.Starting || isRouteStarting
    val isActive = serviceState is MockServiceState.Active
    val showJoystick = joystickMode && isActive && !isRouteSession
    val sessionToken = routeState.sessionToken
    val isMapReady = uiState.loadingState == MapLoadingState.Ready
    val routeProgress = routeState.progressOrNull()
    val activeCoordinate = routeProgress?.coordinate ?: (serviceState as? MockServiceState.Active)?.coordinate
    val routeGeometry = uiState.plannedRoute?.points ?: uiState.routeWaypoints
    val routeSplit = if (isRouteSession && routeProgress != null && routeGeometry.size >= 2) {
        runCatching { RoutePolyline(routeGeometry).splitAt(routeProgress.travelledDistanceMeters) }.getOrNull()
    } else {
        null
    }
    val routeLineTravelled = routeSplit?.travelled?.takeIf { it.size >= 2 }.orEmpty()
    val routeLineRemaining = routeSplit?.remaining?.takeIf { it.size >= 2 } ?: routeGeometry
    val routeMarkerSpeed = JoystickSpeed.closestTo((routeProgress?.speedMetersPerSecond ?: 0.0) * 3.6)
    val favoriteSavedMessage = uiState.favoriteMessage?.let {
        stringResource(R.string.favorite_saved, it)
    }
    val serviceError = serviceState as? MockServiceState.Error

    LaunchedEffect(isStarting, isActive) {
        if (isStarting || isActive) serviceStartErrorMessage = null
    }

    LaunchedEffect(isRouteSession) {
        if (isRouteSession && joystickMode) joystickMode = false
    }

    var joystickCameraFramed by remember { mutableStateOf(false) }
    LaunchedEffect(showJoystick) {
        if (showJoystick) {
            joystickCameraFramed = true
            val coordinate = activeCoordinate ?: uiState.pendingCoordinate
            cameraState.animateTo(
                cameraState.position.copy(
                    target = coordinate.toPosition(),
                    padding = JoystickCameraPadding,
                ),
            )
            context.setJoystickVector(lastJoystickBearing, joystickMagnitude, joystickSpeed, sessionToken)
        } else {
            if (joystickMagnitude > 0f) {
                joystickMagnitude = 0f
                context.setJoystickVector(lastJoystickBearing, 0f, joystickSpeed, sessionToken)
            }
            if (joystickCameraFramed) {
                joystickCameraFramed = false
                cameraState.animateTo(cameraState.position.copy(padding = PaddingValues(0.dp)))
            }
        }
    }

    var routeCameraFramed by remember { mutableStateOf(false) }
    LaunchedEffect(isRouteRunning, routeProgress?.coordinate) {
        if (!isRouteRunning) return@LaunchedEffect
        val coordinate = routeProgress?.coordinate ?: return@LaunchedEffect
        routeCameraFramed = true
        cameraState.animateTo(
            cameraState.position.copy(
                target = coordinate.toPosition(),
                padding = RouteFollowPadding,
            ),
        )
    }
    LaunchedEffect(isRouteSession) {
        if (!isRouteSession && routeCameraFramed) {
            routeCameraFramed = false
            cameraState.animateTo(cameraState.position.copy(padding = PaddingValues(0.dp)))
        }
    }

    LaunchedEffect(activeCoordinate, joystickMagnitude) {
        if (joystickMagnitude > 0f) {
            activeCoordinate?.let { coordinate ->
                viewModel.selectCoordinate(coordinate)
                cameraState.animateTo(
                    cameraState.position.copy(
                        target = coordinate.toPosition(),
                        padding = JoystickCameraPadding,
                    ),
                )
            }
        }
    }

    LaunchedEffect(favoriteSavedMessage) {
        favoriteSavedMessage?.let { message ->
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            viewModel.consumeFavoriteMessage()
        }
    }

    LaunchedEffect(uiState.routeOperationResult) {
        uiState.routeOperationResult?.let { result ->
            if (result.showRoutePreview) showRouteLibrary = false
            Toast.makeText(context, result.message, if (result.isError) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
            viewModel.consumeRouteOperationResult()
            if (result.export != null) {
                viewModel.pendingRouteExport = result.export
                try {
                    createRouteFileLauncher.launch(result.export.fileName)
                } catch (_: ActivityNotFoundException) {
                    viewModel.pendingRouteExport = null
                    Toast.makeText(context, writeDocumentFailed, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    LaunchedEffect(uiState.routeWaypoints, uiState.plannedRoute) {
        uiState.routeWaypoints.takeIf { it.size >= 2 && uiState.plannedRoute == null }?.let { points ->
            cameraState.animateTo(points.previewCameraPosition(cameraState.position))
        }
    }
    LaunchedEffect(uiState.plannedRoute) {
        uiState.plannedRoute?.points?.let { points ->
            cameraState.animateTo(points.previewCameraPosition(cameraState.position))
        }
    }
    LaunchedEffect(routeState, pendingRecentRoute) {
        if (pendingRecentRoute && routeState is RouteRunning) {
            viewModel.recordPlannedRouteAsRecent()
            pendingRecentRoute = false
        } else if (pendingRecentRoute && routeState is RouteFailed) {
            pendingRecentRoute = false
        }
    }
    LaunchedEffect(serviceState, routeState, joystickMagnitude) {
        if (joystickMagnitude > 0f) return@LaunchedEffect
        (serviceState as? MockServiceState.Active)?.coordinate?.let { coordinate ->
            when (routeState) {
                RouteServiceState.Idle -> viewModel.rememberActiveCoordinate(coordinate, recordStaticRecent = true)
                is RouteCompleted -> viewModel.rememberActiveCoordinate(coordinate, recordStaticRecent = false)
                else -> Unit
            }
        }
    }
    documentOperation?.let { operation ->
        AlertDialog(
            onDismissRequest = {
                if (operation == DocumentOperation.Read) documentJob?.cancel()
            },
            title = { Text(stringResource(operation.titleResource)) },
            text = { CircularProgressIndicator() },
            confirmButton = {
                if (operation == DocumentOperation.Read) {
                    TextButton(onClick = { documentJob?.cancel() }) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            },
        )
    }
    serviceError?.let { error ->
        ServiceErrorDialog(
            kind = error.kind,
            onDismiss = MockLocationForegroundService::consumeError,
            onOpenDeveloperOptions = {
                openDeveloperOptions()
                MockLocationForegroundService.consumeError()
            },
        )
    }

    if (showSetupGuide) {
        SetupGuideDialog(
            onOpenDeveloperOptions = { openDeveloperOptions() },
            onOpenBatterySettings = { openBatterySettings() },
            onDismiss = {
                showSetupGuide = false
                viewModel.dismissSetupGuide()
            },
        )
    }

    saveFavoriteCoordinate?.let { coordinate ->
        FavoriteNameDialog(
            title = stringResource(R.string.favorite_new_title),
            initialName = "${coordinate.latitude.formatCoordinate()}, ${coordinate.longitude.formatCoordinate()}",
            onDismiss = { saveFavoriteCoordinate = null },
            onConfirm = { name ->
                viewModel.saveFavorite(name, coordinate)
                saveFavoriteCoordinate = null
            },
        )
    }
    if (showFavorites) {
        FavoritesDialog(
            favorites = favorites,
            recentLocations = recentLocations,
            onSelect = { favorite ->
                showFavorites = false
                val favoriteCoordinate = Coordinate(favorite.latitude, favorite.longitude)
                viewModel.selectCoordinate(favoriteCoordinate)
                when (uiState.routePlanningStep) {
                    RoutePlanningStep.SelectStart -> viewModel.setRouteOrigin(favoriteCoordinate)
                    RoutePlanningStep.SelectDestination -> viewModel.setRouteDestination(favoriteCoordinate)
                    else -> Unit
                }
                coroutineScope.launch {
                    cameraState.animateTo(
                        cameraState.position.copy(
                            target = Position(latitude = favorite.latitude, longitude = favorite.longitude),
                        ),
                    )
                }
            },
            onSelectRecent = { recent ->
                showFavorites = false
                val coordinate = Coordinate(recent.latitude, recent.longitude)
                viewModel.selectCoordinate(coordinate)
                when (uiState.routePlanningStep) {
                    RoutePlanningStep.SelectStart -> viewModel.setRouteOrigin(coordinate)
                    RoutePlanningStep.SelectDestination -> viewModel.setRouteDestination(coordinate)
                    else -> Unit
                }
                coroutineScope.launch {
                    cameraState.animateTo(cameraState.position.copy(target = coordinate.toPosition()))
                }
            },
            onRename = { renameFavorite = it },
            onDelete = { deleteFavorite = it },
            onClearAll = { confirmClearFavorites = true },
            onClearRecentLocations = { confirmClearRecentLocations = true },
            onExportBackup = {
                showFavorites = false
                viewModel.exportFavoritesBackup()
            },
            onImportBackup = {
                showFavorites = false
                importFavoritesBackupLauncher.launch(arrayOf("application/json"))
            },
            onDismiss = { showFavorites = false },
        )
    }
    if (uiState.gpxSegments.isNotEmpty()) {
        GpxSegmentPicker(
            segments = uiState.gpxSegments,
            onSelect = viewModel::selectGpxSegment,
            onDismiss = viewModel::dismissGpxSegments,
        )
    } else if (showRouteLibrary) {
        RouteLibraryDialog(
            savedRoutes = savedRoutes,
            recentRoutes = recentRoutes,
            onLoadSaved = {
                viewModel.loadSavedRoute(it.id)
                showRouteLibrary = false
            },
            onLoadRecent = {
                viewModel.loadRecentRoute(it.id)
                showRouteLibrary = false
            },
            onReverse = {
                viewModel.reverseSavedRoute(it.id)
                showRouteLibrary = false
            },
            onRename = { renameSavedRoute = it },
            onDuplicate = { duplicateSavedRoute = it },
            onDelete = { viewModel.deleteSavedRoute(it.id) },
            onImportGpx = { importGpxLauncher.launch(arrayOf("application/gpx+xml", "text/xml", "application/xml")) },
            onImportBackup = { importBackupLauncher.launch(arrayOf("application/json")) },
            onExportBackup = viewModel::exportRouteBackup,
            onClearRecents = { confirmClearRecents = true },
            onDismiss = { showRouteLibrary = false },
        )
    }
    if (saveRouteName) {
        FavoriteNameDialog(
            title = stringResource(R.string.action_save_route),
            initialName = uiState.activeRouteName ?: stringResource(R.string.default_route_name),
            fieldLabelResource = R.string.route_name,
            onDismiss = { saveRouteName = false },
            onConfirm = {
                viewModel.savePlannedRoute(it)
                saveRouteName = false
            },
        )
    }
    renameSavedRoute?.let { route ->
        FavoriteNameDialog(
            title = stringResource(R.string.route_rename_title),
            initialName = route.name,
            fieldLabelResource = R.string.route_name,
            onDismiss = { renameSavedRoute = null },
            onConfirm = { name ->
                viewModel.renameSavedRoute(route.id, name)
                renameSavedRoute = null
            },
        )
    }
    duplicateSavedRoute?.let { route ->
        FavoriteNameDialog(
            title = stringResource(R.string.route_duplicate_title),
            initialName = stringResource(R.string.route_duplicate_name, route.name),
            fieldLabelResource = R.string.route_name,
            onDismiss = { duplicateSavedRoute = null },
            onConfirm = { name ->
                viewModel.duplicateSavedRoute(route.id, name)
                duplicateSavedRoute = null
            },
        )
    }
    if (showAutoJourney) AutoJourneyDialog(
        onDismiss = { showAutoJourney = false },
        onGenerate = { options ->
            showAutoJourney = false
            routeOptions = routeOptions.copy(
                preset = when (options.transportMode) {
                    com.sora.mockgps.route.RouteTransportMode.Walk -> MovementPreset.Walk
                    com.sora.mockgps.route.RouteTransportMode.Bicycle -> MovementPreset.Bicycle
                    com.sora.mockgps.route.RouteTransportMode.Drive -> MovementPreset.Drive
                },
            )
            val journey = if (options.region == JourneyRegion.CurrentLocation) {
                options.copy(centerCoordinate = uiState.pendingCoordinate)
            } else {
                options
            }
            viewModel.generateAutomaticJourney(journey)
        },
    )
    if (showShapeRoute) ShapeRouteDialog(
        onDismiss = { showShapeRoute = false },
        onGenerate = { shape ->
            showShapeRoute = false
            viewModel.generateShapeRoute(uiState.pendingCoordinate, shape)
        },
    )
    if (confirmClearFavorites) ConfirmClearDialog(
        title = stringResource(R.string.clear_favorites_title),
        message = stringResource(R.string.clear_favorites_message),
        onConfirm = { viewModel.clearFavorites(); confirmClearFavorites = false; showFavorites = false },
        onDismiss = { confirmClearFavorites = false },
    )
    if (confirmClearRecentLocations) ConfirmClearDialog(
        title = stringResource(R.string.clear_recent_locations_title),
        message = stringResource(R.string.clear_recent_locations_message),
        onConfirm = {
            viewModel.clearRecentLocations()
            confirmClearRecentLocations = false
        },
        onDismiss = { confirmClearRecentLocations = false },
    )
    if (confirmClearRecents) ConfirmClearDialog(
        title = stringResource(R.string.clear_history_title),
        message = stringResource(R.string.clear_history_message),
        onConfirm = { viewModel.clearRecentRoutes(); confirmClearRecents = false },
        onDismiss = { confirmClearRecents = false },
    )

    BackHandler(
        enabled = (selectingRouteWaypoint || uiState.isRoutePlanningMode) &&
            !isRouteSession && !showFavorites && renameFavorite == null && deleteFavorite == null,
        onBack = {
            if (selectingRouteWaypoint) selectingRouteWaypoint = false
            else viewModel.navigateBackRoutePlanning()
        },
    )
    renameFavorite?.let { favorite ->
        FavoriteNameDialog(
            title = stringResource(R.string.favorite_rename_title),
            initialName = favorite.name,
            onDismiss = { renameFavorite = null },
            onConfirm = { name ->
                viewModel.renameFavorite(favorite.id, name)
                renameFavorite = null
            },
        )
    }
    deleteFavorite?.let { favorite ->
        DeleteFavoriteDialog(
            favoriteName = favorite.name,
            onConfirm = {
                viewModel.deleteFavorite(favorite.id)
                deleteFavorite = null
            },
            onDismiss = { deleteFavorite = null },
        )
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val compactLayout = maxWidth > maxHeight
        val panelMaxWidth = if (compactLayout) {
            (maxWidth / 2 - 16.dp).coerceAtMost(360.dp)
        } else {
            560.dp
        }
        MapPicker(
            modifier = Modifier.fillMaxSize(),
            mapType = uiState.mapType,
            mapRenderKey = uiState.mapRenderKey,
            loadingState = uiState.loadingState,
            pendingCoordinate = uiState.pendingCoordinate,
            routePoints = routeLineRemaining,
            routeTravelledPoints = routeLineTravelled,
            routeOrigin = uiState.routeOrigin,
            routeDestination = uiState.routeDestination,
            routeWaypoints = uiState.routeWaypoints,
            showRouteControlPoints = uiState.showRouteControlPoints,
            showLandmarks = showLandmarks,
            activeRouteCoordinate = activeCoordinate.takeIf { isRouteSession },
            pendingApplyActiveCoordinate = activeCoordinate?.takeIf {
                isActive && !isRouteSession && !uiState.isRoutePlanningMode &&
                    it != uiState.pendingCoordinate
            },
            userMarker = when {
                showJoystick -> joystickSpeed.markerIcon
                isRouteSession -> routeMarkerSpeed.markerIcon
                else -> null
            },
            userMarkerDescription = when {
                showJoystick -> stringResource(joystickSpeed.labelResource())
                isRouteSession -> stringResource(R.string.route_state_running)
                else -> null
            },
            userMarkerCoordinate = when {
                showJoystick -> activeCoordinate ?: uiState.pendingCoordinate
                isRouteSession -> activeCoordinate
                else -> null
            },
            cameraState = cameraState,
            onMapLoaded = viewModel::onMapLoaded,
            onMapLoadFailed = viewModel::onMapLoadFailed,
            onCameraIdle = viewModel::onCameraIdle,
            onCoordinateSelected = { coordinate ->
                when {
                    selectingRouteWaypoint -> {
                        selectingRouteWaypoint = false
                        viewModel.addRouteWaypoint(coordinate)
                    }
                    uiState.routePlanningStep == RoutePlanningStep.SelectStart -> {
                        viewModel.setRouteOrigin(coordinate)
                    }
                    uiState.routePlanningStep == RoutePlanningStep.SelectDestination -> {
                        viewModel.setRouteDestination(coordinate)
                    }
                    uiState.routePlanningStep == RoutePlanningStep.Inactive -> {
                        viewModel.selectCoordinate(coordinate)
                    }
                }
            },
            onRetry = viewModel::retryMap,
        )
        val routeMapPrompt = when {
            selectingRouteWaypoint -> stringResource(R.string.route_map_prompt_stop)
            uiState.routeError != null -> uiState.routeError
            uiState.routePlanningStep == RoutePlanningStep.SelectStart -> stringResource(R.string.route_map_prompt_start)
            uiState.routePlanningStep == RoutePlanningStep.SelectDestination -> stringResource(R.string.route_map_prompt_destination)
            uiState.routePlanningStep == RoutePlanningStep.Planning -> stringResource(R.string.route_map_prompt_planning)
            uiState.routePlanningStep == RoutePlanningStep.Preview && !uiState.showRouteControlPoints -> uiState.activeRouteName
            else -> null
        }
        routeMapPrompt?.let { prompt ->
            Surface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 8.dp, start = 16.dp, end = 16.dp),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                tonalElevation = 2.dp,
                shadowElevation = 4.dp,
            ) {
                Text(
                    text = prompt,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (uiState.routeError != null) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                )
            }
        }
        val goToCurrentLocation: () -> Unit = {
            if (!context.hasLocationPermission()) {
                pendingCurrentLocation = true
                permissionLauncher.launch(
                    arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                )
            } else {
                resolveCurrentLocation { coordinate ->
                    viewModel.selectCoordinate(coordinate)
                    coroutineScope.launch {
                        cameraState.animateTo(cameraState.position.copy(target = coordinate.toPosition()))
                    }
                }
            }
        }
        val currentLocationLabel = stringResource(R.string.action_use_current_location)
        val configuration = LocalConfiguration.current
        val imeVisible = WindowInsets.ime.asPaddingValues().calculateBottomPadding() > 0.dp
        val slotEligible = !compactLayout &&
            maxHeight >= 560.dp &&
            !imeVisible &&
            configuration.fontScale <= 1.6f
        val pausedByInteraction = showJoystick ||
            isStarting ||
            showSetupGuide ||
            showRemoveAds ||
            showAutoJourney
        val lifecycleOwner = LocalLifecycleOwner.current
        val lifecycleState by lifecycleOwner.lifecycle.currentStateAsState()
        val adsEligibility = AdsEligibility(
            activityResumed = lifecycleState.isAtLeast(Lifecycle.State.RESUMED),
            entitlement = entitlement.state,
            adsEnabled = uiState.remoteAdsEnabled,
            canRequestAds = consent.canRequestAds,
            slotEligible = slotEligible,
            pausedByInteraction = pausedByInteraction,
        )
        val adsController = monetization?.adsController
        val adsAction = remember(adsEligibility, adsController) {
            adsController?.onEligibilityChanged(adsEligibility) ?: AdsAction.Destroy
        }
        val showBanner = adsAction == AdsAction.Load || adsAction == AdsAction.Keep
        val density = LocalDensity.current
        var dockHeightPx by remember { mutableIntStateOf(0) }
        val dockClearance = with(density) { dockHeightPx.toDp() }
        val chromeBottomPadding = when {
            compactLayout -> 24.dp
            dockClearance > 0.dp -> dockClearance + 12.dp + if (showBanner) 72.dp else 0.dp
            showBanner -> 228.dp
            else -> 180.dp
        }
        LaunchedEffect(showBanner) {
            if (showBanner && !adsInitialized) {
                adsInitialized = true
                MobileAds.initialize(context)
            }
        }
        if (showJoystick) {
            JoystickSpeedCard(
                selectedSpeed = joystickSpeed,
                enabled = true,
                onSpeedChange = { speed ->
                    joystickSpeed = speed
                    if (joystickMagnitude > 0f) {
                        context.setJoystickVector(
                            lastJoystickBearing,
                            joystickMagnitude,
                            speed,
                            sessionToken,
                        )
                    }
                },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 48.dp, start = 16.dp, end = 16.dp),
            )
            JoystickOverlay(
                enabled = true,
                selectedSpeed = joystickSpeed,
                onVectorChange = { bearing, magnitude ->
                    lastJoystickBearing = bearing
                    joystickMagnitude = magnitude
                    context.setJoystickVector(bearing, magnitude, joystickSpeed, sessionToken)
                },
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .navigationBarsPadding()
                    .padding(
                        start = 16.dp,
                        bottom = chromeBottomPadding,
                    ),
            )
        }
        Column(
            modifier = Modifier
                .align(if (compactLayout) Alignment.CenterEnd else Alignment.BottomCenter)
                .then(if (compactLayout) Modifier else Modifier.fillMaxWidth())
                .navigationBarsPadding()
                .onSizeChanged { dockHeightPx = it.height }
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
        MapControlPanel(
            pendingCoordinate = uiState.pendingCoordinate,
            activeCoordinate = activeCoordinate,
            showCoordinates = uiState.showCoordinates,
            showLandmarks = showLandmarks,
            permissionMessage = serviceStartErrorMessage ?: permissionMessage,
            isResolvingCurrentLocation = isResolvingCurrentLocation,
            compactLayout = compactLayout,
            panelMaxWidth = panelMaxWidth,
            mapType = uiState.mapType,
            isMapReady = isMapReady,
            isStarting = isStarting,
            isActive = isActive,
            isRouteSession = isRouteSession,
            routePaused = isRoutePaused,
            routeProgress = routeProgress,
            routeResult = routeState.takeIf { it is RouteCompleted || it is RouteFailed },
            routeOptions = routeOptions,
            onRouteOptionsChange = { routeOptions = it },
            favoritesCount = favorites.size,
            routePlanningStep = uiState.routePlanningStep,
            routeOrigin = uiState.routeOrigin,
            routeDestination = uiState.routeDestination,
            routeWaypoints = uiState.routeWaypoints,
            plannedRoute = uiState.plannedRoute,
            isPlanningRoute = uiState.isPlanningRoute,
            routeError = uiState.routeError,
            automaticJourneyMayExceedTarget = uiState.automaticJourneyMayExceedTarget,
            automaticJourneyRecoveryAvailable = uiState.automaticJourneyRecoveryAvailable,
            automaticJourneyRecoveryKind = uiState.automaticJourneyRecoveryKind,
            activeRouteName = uiState.activeRouteName,
            placeSearchQuery = uiState.placeSearchQuery,
            isPlaceSearching = uiState.isPlaceSearching,
            placeSearchPhase = uiState.placeSearchPhase,
            placeSearchResults = uiState.placeSearchResults,
            placeSearchAttribution = uiState.placeSearchAttribution,
            placeSearchError = uiState.placeSearchError,
            placeSearchSubmitEnabled = uiState.placeSearchSubmitEnabled,
            onPlaceSearchQueryChanged = viewModel::onPlaceSearchQueryChanged,
            onPlaceSearchSubmit = viewModel::submitPlaceSearch,
            onPlaceSelected = { result ->
                viewModel.selectCoordinate(result.coordinate)
                coroutineScope.launch { cameraState.animateTo(cameraState.position.copy(target = result.coordinate.toPosition())) }
            },
            onShowCoordinatesChange = viewModel::setShowCoordinates,
            onShowLandmarksChange = { showLandmarks = it },
            updateIntervalMillis = uiState.updateIntervalMillis,
            accuracyMeters = uiState.accuracyMeters,
            onCycleUpdateInterval = viewModel::cycleUpdateIntervalMillis,
            onCycleAccuracy = viewModel::cycleAccuracyMeters,
            onToggleMapType = viewModel::toggleMapType,
            onOpenDeveloperOptions = { openDeveloperOptions() },
            onOpenBatterySettings = { openBatterySettings() },
            onShowSetupGuide = { showSetupGuide = true },
            onShowRemoveAds = { showRemoveAds = true },
            onShowAboutPrivacy = { showAboutPrivacy = true },
            onUseCurrentLocation = goToCurrentLocation,
            onSaveFavorite = { saveFavoriteCoordinate = uiState.pendingCoordinate },
            onShowFavorites = { showFavorites = true },
            onShowRouteLibrary = { showRouteLibrary = true },
            onSaveRoute = { saveRouteName = true },
            onExportGpx = viewModel::exportPlannedRouteGpx,
            onBeginRoutePlanning = {
                joystickMode = false
                viewModel.beginRoutePlanning()
            },
            onShowAutoJourney = {
                joystickMode = false
                showAutoJourney = true
            },
            onRegenerateAutomaticJourney = viewModel::regenerateAutomaticJourney,
            onShowShapeRoute = {
                joystickMode = false
                showShapeRoute = true
            },
            joystickMode = joystickMode,
            joystickSpeed = joystickSpeed,
            onJoystickSpeedChange = { speed ->
                joystickSpeed = speed
                if (showJoystick && joystickMagnitude > 0f) {
                    context.setJoystickVector(lastJoystickBearing, joystickMagnitude, speed, sessionToken)
                }
            },
            onStartJoystick = {
                joystickMode = true
                pendingRouteStart = false
                val permissions = context.requiredRuntimePermissions(notificationPermissionHandled)
                if (permissions.isEmpty()) {
                    serviceStartErrorMessage = null
                    applyServiceStartOutcome(context.startMockService(
                        uiState.pendingCoordinate, uiState.updateIntervalMillis, uiState.accuracyMeters,
                    ))
                } else {
                    permissionLauncher.launch(permissions.toTypedArray())
                }
            },
            onEnableJoystick = { joystickMode = true },
            onExitJoystick = {
                if (joystickMagnitude > 0f) {
                    context.setJoystickVector(lastJoystickBearing, 0f, joystickSpeed, sessionToken)
                    joystickMagnitude = 0f
                }
                joystickMode = false
            },
            onPlanRoute = viewModel::planBicycleRoute,
            onEditRouteOrigin = viewModel::editRouteOrigin,
            onEditRouteDestination = viewModel::editRouteDestination,
            onAddRouteWaypoint = { selectingRouteWaypoint = true },
            onCancelRouteWaypointSelection = { selectingRouteWaypoint = false },
            onRemoveRouteWaypoint = viewModel::removeRouteWaypoint,
            onMoveRouteWaypoint = viewModel::moveRouteWaypoint,
            onSwapRouteEndpoints = viewModel::swapRouteEndpoints,
            onClearRoute = viewModel::clearRoute,
            onStart = {
                pendingRouteStart = false
                val permissions = context.requiredRuntimePermissions(notificationPermissionHandled)
                if (permissions.isEmpty()) {
                    serviceStartErrorMessage = null
                    applyServiceStartOutcome(context.startMockService(
                        uiState.pendingCoordinate, uiState.updateIntervalMillis, uiState.accuracyMeters,
                    ))
                } else {
                    permissionLauncher.launch(permissions.toTypedArray())
                }
            },
            onStartRoute = {
                joystickMode = false
                uiState.plannedRoute?.points?.let { points ->
                    val permissions = context.requiredRuntimePermissions(notificationPermissionHandled)
                    if (permissions.isNotEmpty()) {
                        pendingRouteStart = true
                        permissionLauncher.launch(permissions.toTypedArray())
                        return@let
                    }
                    fun startRouteNow() {
                        pendingRecentRoute = true
                        serviceStartErrorMessage = null
                        val outcome = context.startRouteService(
                            points,
                            routeOptions,
                            uiState.updateIntervalMillis,
                            uiState.accuracyMeters,
                            routeName = uiState.activeRouteName,
                        )
                        if (outcome != ForegroundServiceStartOutcome.Started) {
                            pendingRecentRoute = false
                        }
                        applyServiceStartOutcome(outcome)
                    }
                    if (isActive && !isRouteSession) {
                        if (routeStartQueued) return@let
                        routeStartQueued = true
                        context.startService(
                            MockLocationForegroundService.stopIntent(context, routeState.sessionToken),
                        )
                        coroutineScope.launch {
                            val settled = withTimeoutOrNull(ROUTE_START_AFTER_STOP_TIMEOUT_MILLIS) {
                                MockLocationForegroundService.state.first {
                                    it is MockServiceState.Idle || it is MockServiceState.Error
                                }
                            }
                            routeStartQueued = false
                            if (settled is MockServiceState.Idle) startRouteNow()
                        }
                    } else {
                        startRouteNow()
                    }
                }
            },
            onPauseResumeRoute = {
                context.startService(
                    if (isRoutePaused) MockLocationForegroundService.resumeRouteIntent(context, routeState.sessionToken)
                    else MockLocationForegroundService.pauseRouteIntent(context, routeState.sessionToken),
                )
            },
            onApply = {
                context.startService(
                    MockLocationForegroundService.updateIntent(context, uiState.pendingCoordinate),
                )
            },
            onStop = {
                joystickMode = false
                context.startService(MockLocationForegroundService.stopIntent(context, routeState.sessionToken))
            },
            modifier = Modifier.fillMaxWidth(),
        )
        AdaptiveBanner(
            adUnitId = BuildConfig.ADMOB_BANNER_UNIT_ID,
            visible = showBanner,
            loadToken = bannerLoadToken,
            modifier = Modifier.fillMaxWidth(),
        )
        }
        Surface(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(
                    end = if (compactLayout) (panelMaxWidth + 20.dp) else 16.dp,
                    bottom = chromeBottomPadding,
                ),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
            tonalElevation = 2.dp,
            shadowElevation = 4.dp,
            border = androidx.compose.foundation.BorderStroke(
                1.dp,
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f),
            ),
        ) {
            IconButton(
                onClick = goToCurrentLocation,
                enabled = !isResolvingCurrentLocation,
                modifier = Modifier
                    .size(48.dp)
                    .semantics { contentDescription = currentLocationLabel },
            ) {
                if (isResolvingCurrentLocation) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                } else {
                    Icon(
                        imageVector = Icons.Filled.LocationOn,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
    if (showRemoveAds && monetization != null) {
        val activity = context as? android.app.Activity
        RemoveAdsDialog(
            snapshot = entitlement,
            onPurchase = {
                activity?.let { monetization.entitlementRepository.launchPurchase(it) }
            },
            onRestore = {
                coroutineScope.launch { monetization.entitlementRepository.restore() }
            },
            onDismiss = { showRemoveAds = false },
        )
    }
    if (showAboutPrivacy) {
        val activity = context as? android.app.Activity
        AboutAndPrivacyDialog(
            privacyPolicyUrl = BuildConfig.PRIVACY_POLICY_URL,
            supportUrl = BuildConfig.SUPPORT_URL,
            privacyOptionsRequired = consent.privacyOptionsRequired,
            onPrivacyOptions = {
                activity?.let { monetization?.consentRepository?.showPrivacyOptions(it) }
            },
            onDismiss = { showAboutPrivacy = false },
        )
    }
}

private const val ROUTE_START_AFTER_STOP_TIMEOUT_MILLIS = 5_000L

/** Keeps the joystick user marker in the open map, below the speed card and above the dock. */
private val JoystickCameraPadding = PaddingValues(top = 300.dp, bottom = 200.dp)
private val RouteFollowPadding = PaddingValues(top = 120.dp, bottom = 340.dp)

private fun RouteServiceState.progressOrNull(): RouteProgress? = when (this) {
    RouteServiceState.Idle -> null
    is RouteStarting -> progress
    is RouteRunning -> progress
    is RoutePaused -> progress
    is RouteCompleted -> progress
    is RouteFailed -> lastProgress
}

