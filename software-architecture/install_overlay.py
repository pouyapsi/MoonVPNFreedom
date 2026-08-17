#!/usr/bin/env python3
"""Idempotently connects the additive Smart Path module to the existing UI."""

from __future__ import annotations

from pathlib import Path
import shutil
import sys


ROOT = Path(__file__).resolve().parent
NAVIGATION = ROOT / "app/src/main/java/com/moonvpn/freedom/navigation/Navigation.kt"
SAVED_SERVERS = ROOT / "app/src/main/java/com/moonvpn/freedom/feature/server/SavedServersScreen.kt"


def backup_once(path: Path) -> None:
    backup = path.with_suffix(path.suffix + ".moonvpn-smartpath.bak")
    if not backup.exists():
        shutil.copy2(path, backup)


def replace_once(text: str, anchor: str, replacement: str, label: str) -> str:
    if replacement in text:
        return text
    if anchor not in text:
        raise RuntimeError(f"Could not find {label} anchor. The source file has changed.")
    return text.replace(anchor, replacement, 1)


def patch_navigation() -> None:
    if not NAVIGATION.exists():
        raise FileNotFoundError(NAVIGATION)
    backup_once(NAVIGATION)
    text = NAVIGATION.read_text(encoding="utf-8")

    import_line = "import com.moonvpn.freedom.feature.pathoptimizer.ui.PathOptimizationScreen"
    if import_line not in text:
        anchor = "import com.moonvpn.freedom.feature.testing.ConfigurationCheckScreen"
        text = replace_once(
            text,
            anchor,
            anchor + "\n" + import_line,
            "Navigation import",
        )

    route_line = '    const val PathOptimization = "path_optimization"'
    if route_line not in text:
        anchor = '    const val ConfigurationCheck = "configuration_check"'
        text = replace_once(
            text,
            anchor,
            anchor + "\n" + route_line,
            "Navigation route",
        )

    destination = """        composable(Routes.PathOptimization) {
            PathOptimizationScreen(navController)
        }
"""
    if destination not in text:
        anchor = """        composable(Routes.ConfigurationCheck) {
            ConfigurationCheckScreen(navController)
        }
"""
        text = replace_once(
            text,
            anchor,
            anchor + destination,
            "Navigation destination",
        )

    NAVIGATION.write_text(text, encoding="utf-8")


def patch_saved_servers() -> None:
    if not SAVED_SERVERS.exists():
        raise FileNotFoundError(SAVED_SERVERS)
    backup_once(SAVED_SERVERS)
    text = SAVED_SERVERS.read_text(encoding="utf-8")

    button = """                    OutlinedButton(
                        onClick = {
                            ServerRepository.selectServer(server.id)
                            navController.navigate(Routes.PathOptimization)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(localText(
                            "بررسی و بهینه‌سازی مسیر",
                            "Analyze and optimize path",
                            "Проверить и оптимизировать маршрут",
                            "分析并优化路径"
                        ))
                    }
"""
    if button not in text:
        anchor = """                    OutlinedButton(
                        onClick = {
                            ServerRepository.selectServer(server.id)
                            navController.navigate(Routes.Relay)
                        },
"""
        text = replace_once(
            text,
            anchor,
            button + anchor,
            "Saved servers Relay button",
        )

    SAVED_SERVERS.write_text(text, encoding="utf-8")


def verify_new_sources() -> None:
    required = [
        ROOT / "app/src/main/java/com/moonvpn/freedom/feature/pathoptimizer/ui/PathOptimizationScreen.kt",
        ROOT / "app/src/main/java/com/moonvpn/freedom/feature/pathoptimizer/engine/SmartPathOptimizationEngine.kt",
        ROOT / "app/src/main/java/com/moonvpn/freedom/automation/panelv2/OfficialPanelCommandCatalog.kt",
    ]
    missing = [str(path) for path in required if not path.exists()]
    if missing:
        raise RuntimeError("Overlay is incomplete:\n" + "\n".join(missing))


def main() -> int:
    try:
        verify_new_sources()
        patch_navigation()
        patch_saved_servers()
    except Exception as error:
        print(f"ERROR: {error}", file=sys.stderr)
        return 1

    print("Smart Path overlay was connected successfully.")
    print("Next: run ./gradlew assembleDebug (or .\\gradlew.bat assembleDebug).")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
