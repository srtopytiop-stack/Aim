package com.example.ui

import com.example.model.AimSource
import com.example.model.BallType
import com.example.model.FeltProfile
import com.example.vision.ScenarioPreset

data class AppStrings(
  val isArabic: Boolean,
  val appTitle: String,
  val subtitleTagline: String,
  val tabControl: String,
  val tabCalibration: String,
  val tabDiagnostics: String,
  val statusLive: String,
  val statusStandby: String,
  val openCvReady: String,
  val openCvFallback: String,
  val startCaptureOverlay: String,
  val stopCaptureOverlay: String,
  val overlayVisibilityLabel: String,
  val overlayVisibleDesc: String,
  val permissionsTitle: String,
  val overlayPermTitle: String,
  val notifPermTitle: String,
  val permGranted: String,
  val permGrantAction: String,
  val interactiveTableTitle: String,
  val interactiveTableHint: String,
  val shotTelemetryCut: String,
  val shotTelemetryTarget: String,
  val shotTelemetryPocket: String,
  val aimSweepLabel: String,
  val manualAngleTitle: String,
  val angleOffsetLabel: String,
  val resetAngle: String,
  val spinControlsTitle: String,
  val englishSpinLabel: String,
  val followDrawLabel: String,
  val calibrationModeTitle: String,
  val calibrationModeDesc: String,
  val autoDetectTableLabel: String,
  val feltProfileLabel: String,
  val resetCorners: String,
  val cornerHint: String,
  val stylingTitle: String,
  val primaryColorLabel: String,
  val secondaryColorLabel: String,
  val opacityLabel: String,
  val thicknessLabel: String,
  val showGhostBallLabel: String,
  val showIdealVsCalibratedLabel: String,
  val showBallDiagnosticsLabel: String,
  val physicsCalibrationTitle: String,
  val physicsPresetPro: String,
  val physicsPresetClub: String,
  val physicsPresetSlow: String,
  val ballRestitutionLabel: String,
  val cushionRestitutionLabel: String,
  val clothFrictionLabel: String,
  val adaptiveFpsLabel: String,
  val confidenceTitle: String,
  val overallConfidence: String,
  val tableLockConfidence: String,
  val aimDetectionLabel: String,
  val pocketLockLabel: String,
  val noPocketLock: String,
  val telemetryTitle: String,
  val latencyLabel: String,
  val captureFpsLabel: String,
  val processingFpsLabel: String,
  val adaptiveIntervalLabel: String,
  val memoryLabel: String,
  val cpuTimeLabel: String,
  val droppedFramesLabel: String,
  val visionLabTitle: String,
  val runSampleTest: String,
  val pickScreenshot: String,
  val runBenchmark: String,
  val benchmarkTitle: String,
  val lastAnalyzedPrefix: String,
  val detectedBallsTitle: String,
  val noBallsDetected: String,
  val occludedBadge: String,
  val languageSwitchLabel: String,
  val policyNotice: String,
) {
  fun ballTypeLabel(type: BallType): String =
    if (isArabic) {
      when (type) {
        BallType.CUE -> "الكرة البيضاء"
        BallType.SOLID -> "كرة كاملة"
        BallType.STRIPE -> "كرة مخططة"
        BallType.EIGHT_BALL -> "كرة 8"
        BallType.UNKNOWN -> "غير محدد"
      }
    } else {
      when (type) {
        BallType.CUE -> "Cue Ball"
        BallType.SOLID -> "Solid"
        BallType.STRIPE -> "Stripe"
        BallType.EIGHT_BALL -> "8-Ball"
        BallType.UNKNOWN -> "Unknown"
      }
    }

  fun feltLabel(profile: FeltProfile): String =
    if (isArabic) {
      when (profile) {
        FeltProfile.AUTO_DETECT -> "تلقائي"
        FeltProfile.EMERALD_GREEN -> "أخضر زمردي"
        FeltProfile.TOURNAMENT_BLUE -> "أزرق بطولات"
        FeltProfile.BURGUNDY_CLOTH -> "عنابي"
      }
    } else {
      when (profile) {
        FeltProfile.AUTO_DETECT -> "Auto"
        FeltProfile.EMERALD_GREEN -> "Emerald"
        FeltProfile.TOURNAMENT_BLUE -> "Blue"
        FeltProfile.BURGUNDY_CLOTH -> "Burgundy"
      }
    }

  fun aimSourceLabel(source: AimSource): String =
    if (isArabic) {
      when (source) {
        AimSource.CUE_STICK_VISION -> "رؤية العصا"
        AimSource.AIM_LINE_PROJECTION -> "إسقاط المسار"
        AimSource.MANUAL_OVERRIDE -> "توجيه يدوي"
      }
    } else {
      when (source) {
        AimSource.CUE_STICK_VISION -> "Cue Stick Vision"
        AimSource.AIM_LINE_PROJECTION -> "Aim Line"
        AimSource.MANUAL_OVERRIDE -> "Manual Override"
      }
    }

  fun scenarioLabel(preset: ScenarioPreset): String =
    if (isArabic) {
      when (preset) {
        ScenarioPreset.STANDARD_CUT -> "ضربة قطع"
        ScenarioPreset.BANK_REBOUND -> "ارتداد حافة"
        ScenarioPreset.CLUSTER_BREAK -> "تفريق"
        ScenarioPreset.EIGHT_BALL_POT -> "إسقاط 8"
      }
    } else {
      when (preset) {
        ScenarioPreset.STANDARD_CUT -> "Cut Shot"
        ScenarioPreset.BANK_REBOUND -> "Bank Shot"
        ScenarioPreset.CLUSTER_BREAK -> "Cluster"
        ScenarioPreset.EIGHT_BALL_POT -> "8-Ball"
      }
    }

  fun pocketShortName(nameKey: String): String =
    when (nameKey) {
      "pocket_tl" -> if (isArabic) "أعلى يسار" else "Top-Left"
      "pocket_tm" -> if (isArabic) "أعلى وسط" else "Top-Side"
      "pocket_tr" -> if (isArabic) "أعلى يمين" else "Top-Right"
      "pocket_bl" -> if (isArabic) "أسفل يسار" else "Bot-Left"
      "pocket_bm" -> if (isArabic) "أسفل وسط" else "Bot-Side"
      "pocket_br" -> if (isArabic) "أسفل يمين" else "Bot-Right"
      else -> nameKey
    }
}

val StringsEn =
  AppStrings(
    isArabic = false,
    appTitle = "Pool Vision",
    subtitleTagline = "Real-time CV Trajectory & Physics HUD",
    tabControl = "Control",
    tabCalibration = "Calibrate",
    tabDiagnostics = "Diagnostics",
    statusLive = "CAPTURE LIVE",
    statusStandby = "STANDBY",
    openCvReady = "OpenCV Native Active",
    openCvFallback = "Kotlin Vision Fallback",
    startCaptureOverlay = "Start Capture & Overlay",
    stopCaptureOverlay = "Stop Capture & Overlay",
    overlayVisibilityLabel = "Show Trajectory Overlay",
    overlayVisibleDesc = "Toggle floating lines without stopping capture",
    permissionsTitle = "Android Permissions",
    overlayPermTitle = "Draw Over Other Apps",
    notifPermTitle = "Foreground Notifications",
    permGranted = "Granted",
    permGrantAction = "Grant",
    interactiveTableTitle = "Normalized Table & Aim Simulator",
    interactiveTableHint = "Drag anywhere on the felt to test cut angles, rebounds & ghost ball",
    shotTelemetryCut = "Cut Angle",
    shotTelemetryTarget = "Target",
    shotTelemetryPocket = "Pocket",
    aimSweepLabel = "Preview Aim Angle",
    manualAngleTitle = "Manual Angle Correction",
    angleOffsetLabel = "Fine Offset",
    resetAngle = "Reset 0°",
    spinControlsTitle = "Empirical Spin Approximation",
    englishSpinLabel = "Side English",
    followDrawLabel = "Follow / Draw",
    calibrationModeTitle = "Table Calibration Mode",
    calibrationModeDesc = "Display corner alignment frame & 6-pocket targets on overlay",
    autoDetectTableLabel = "Auto-Detect Table Felt",
    feltProfileLabel = "Cloth Color Profile",
    resetCorners = "Reset Corners",
    cornerHint = "Drag TL / TR / BR / BL handles to calibrate perspective homography",
    stylingTitle = "Overlay Appearance",
    primaryColorLabel = "Cue Path Color",
    secondaryColorLabel = "Object Ball Color",
    opacityLabel = "Opacity",
    thicknessLabel = "Line Thickness",
    showGhostBallLabel = "Ghost Ball & Impact Reticle",
    showIdealVsCalibratedLabel = "Compare Ideal vs Calibrated Path",
    showBallDiagnosticsLabel = "Show Ball Classification Rings",
    physicsCalibrationTitle = "2D Physics Coefficients",
    physicsPresetPro = "Pro Fast",
    physicsPresetClub = "Club Std",
    physicsPresetSlow = "Slow Felt",
    ballRestitutionLabel = "Ball Restitution (e)",
    cushionRestitutionLabel = "Cushion Bounce",
    clothFrictionLabel = "Cloth Friction (μ)",
    adaptiveFpsLabel = "Max Adaptive CV FPS",
    confidenceTitle = "Detection Confidence",
    overallConfidence = "Pipeline Confidence",
    tableLockConfidence = "Table Lock",
    aimDetectionLabel = "Aim Vector",
    pocketLockLabel = "Pocket Prediction",
    noPocketLock = "No direct pocket entry",
    telemetryTitle = "Performance Telemetry",
    latencyLabel = "Latency",
    captureFpsLabel = "Capture FPS",
    processingFpsLabel = "CV FPS",
    adaptiveIntervalLabel = "Adaptive Step",
    memoryLabel = "Memory",
    cpuTimeLabel = "CPU Thread",
    droppedFramesLabel = "Dropped",
    visionLabTitle = "Screenshot Vision & Physics Lab",
    runSampleTest = "Analyze Sample",
    pickScreenshot = "Pick Screenshot",
    runBenchmark = "Run Accuracy Benchmark",
    benchmarkTitle = "Synthetic Vision Benchmark",
    lastAnalyzedPrefix = "Source:",
    detectedBallsTitle = "Detected Balls (Normalized 0..1)",
    noBallsDetected = "No balls detected in current frame",
    occludedBadge = "Occluded",
    languageSwitchLabel = "العربية",
    policyNotice = "Manual play visual aid only. Uses official MediaProjection & zero-touch overlay.",
  )

val StringsAr =
  AppStrings(
    isArabic = true,
    appTitle = "Pool Vision",
    subtitleTagline = "تحليل مسار البلياردو بالرؤية الحاسوبية والفيزياء",
    tabControl = "التحكم",
    tabCalibration = "المعايرة",
    tabDiagnostics = "التشخيص",
    statusLive = "البث نشط",
    statusStandby = "في الانتظار",
    openCvReady = "OpenCV نشط",
    openCvFallback = "وضع التحليل الاحتياطي",
    startCaptureOverlay = "بدء الالتقاط والتراكب",
    stopCaptureOverlay = "إيقاف الالتقاط والتراكب",
    overlayVisibilityLabel = "إظهار خطوط المسار",
    overlayVisibleDesc = "إخفاء أو إظهار التراكب دون إيقاف الالتقاط",
    permissionsTitle = "أذونات أندرويد المطلوبة",
    overlayPermTitle = "الظهور فوق التطبيقات",
    notifPermTitle = "إشعارات الخدمة النشطة",
    permGranted = "ممنوح",
    permGrantAction = "تفعيل",
    interactiveTableTitle = "محاكي الطاولة الموحّدة والتوجيه",
    interactiveTableHint = "اسحب في أي مكان على الطاولة لاختبار زوايا القطع والارتداد والكرة الشبح",
    shotTelemetryCut = "زاوية القطع",
    shotTelemetryTarget = "الهدف",
    shotTelemetryPocket = "الجيب",
    aimSweepLabel = "زاوية المعاينة",
    manualAngleTitle = "تصحيح الزاوية اليدوي",
    angleOffsetLabel = "ضبط دقيق",
    resetAngle = "تصفير 0°",
    spinControlsTitle = "تقريب الدوران والاحتكاك",
    englishSpinLabel = "دوران جانبي (English)",
    followDrawLabel = "تتبع / سحب",
    calibrationModeTitle = "وضع معايرة الطاولة",
    calibrationModeDesc = "عرض إطار الحدود والجيوب الستة على التراكب",
    autoDetectTableLabel = "اكتشاف الطاولة تلقائياً",
    feltProfileLabel = "لون قماش الطاولة",
    resetCorners = "إعادة ضبط الزوايا",
    cornerHint = "اسحب الزوايا الأربع لمعايرة المنظور الهندسي بدقة",
    stylingTitle = "مظهر التراكب",
    primaryColorLabel = "لون مسار الكرة البيضاء",
    secondaryColorLabel = "لون مسار الكرة الهدف",
    opacityLabel = "الشفافية",
    thicknessLabel = "سُمك الخط",
    showGhostBallLabel = "عرض الكرة الشبح ونقطة التصادم",
    showIdealVsCalibratedLabel = "مقارنة المسار المثالي بالمعاير",
    showBallDiagnosticsLabel = "حلقات تشخيص تصنيف الكرات",
    physicsCalibrationTitle = "معاملات الفيزياء ثنائية الأبعاد",
    physicsPresetPro = "احترافي سريع",
    physicsPresetClub = "نادي قياسي",
    physicsPresetSlow = "قماش بطيء",
    ballRestitutionLabel = "معامل ارتداد الكرات (e)",
    cushionRestitutionLabel = "ارتداد الحواف",
    clothFrictionLabel = "احتكاك القماش (μ)",
    adaptiveFpsLabel = "الحد الأقصى لمعدل التحليل",
    confidenceTitle = "مؤشرات الثقة في الاكتشاف",
    overallConfidence = "الثقة الإجمالية",
    tableLockConfidence = "تثبيت الطاولة",
    aimDetectionLabel = "اتجاه التصويب",
    pocketLockLabel = "توقع الجيب",
    noPocketLock = "لا يوجد دخول مباشر للجيب",
    telemetryTitle = "قياس الأداء والموارد",
    latencyLabel = "زمن المعالجة",
    captureFpsLabel = "معدل الالتقاط",
    processingFpsLabel = "معدل الرؤية",
    adaptiveIntervalLabel = "الفاصل التكيّفي",
    memoryLabel = "الذاكرة",
    cpuTimeLabel = "وقت المعالج",
    droppedFramesLabel = "إطارات متجاوزة",
    visionLabTitle = "مختبر اختبار اللقطات والرؤية",
    runSampleTest = "تحليل صورة قياسية",
    pickScreenshot = "اختيار لقطة شاشة",
    runBenchmark = "تشغيل اختبار الدقة الشامل",
    benchmarkTitle = "نتيجة اختبار الدقة الاصطناعي",
    lastAnalyzedPrefix = "المصدر:",
    detectedBallsTitle = "الكرات المكتشفة (إحداثيات 0..1)",
    noBallsDetected = "لم يتم اكتشاف كرات في الإطار الحالي",
    occludedBadge = "محجوبة جزئياً",
    languageSwitchLabel = "EN",
    policyNotice = "أداة مساعدة بصرية للعب اليدوي فقط عبر MediaProjection وتراكب غير تفاعلي.",
  )
