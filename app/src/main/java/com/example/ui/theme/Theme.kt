package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

private val PoolVisionColorScheme =
  darkColorScheme(
    primary = ElectricCyan,
    onPrimary = ObsidianSlate,
    primaryContainer = CyanContainer,
    onPrimaryContainer = OnCyanContainer,
    secondary = TournamentGold,
    onSecondary = ObsidianSlate,
    secondaryContainer = GoldContainer,
    onSecondaryContainer = OnGoldContainer,
    tertiary = PocketEmerald,
    onTertiary = ObsidianSlate,
    tertiaryContainer = EmeraldContainer,
    onTertiaryContainer = OnEmeraldContainer,
    background = ObsidianSlate,
    onBackground = CrispMintText,
    surface = DeepFeltSurface,
    onSurface = CrispMintText,
    surfaceVariant = ElevatedFeltCard,
    onSurfaceVariant = MutedSageText,
    surfaceContainerHigh = HighestFeltSurface,
    outline = HairlineBorder,
    error = AlertCrimson,
  )

@Composable
fun PoolVisionTheme(
  isArabic: Boolean = false,
  content: @Composable () -> Unit,
) {
  val layoutDirection = if (isArabic) LayoutDirection.Rtl else LayoutDirection.Ltr
  CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
    MaterialTheme(
      colorScheme = PoolVisionColorScheme,
      typography = buildAppTypography(isArabic),
      content = content,
    )
  }
}
