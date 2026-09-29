package com.moonvpn.freedom.installer.panels.hiddify

/**
 * Runtime paths shared by the stable Hiddify Manager layout and the version 13 layout.
 *
 * The production installer deliberately stays on Hiddify's release channel. The audited
 * prerelease is recorded here only so an existing installation can be resumed and verified
 * without assuming the old directory structure.
 */
internal object HiddifyRuntimeCompatibility {
    const val INSTALL_CHANNEL = "release"
    const val LAST_VERIFIED_STABLE = "12.3.3"
    const val LAST_AUDITED_PRERELEASE = "13.0.0b10"

    val shellHelpers = """
        hiddify_manager_version() {
          base="${'$'}1"
          version=${'$'}(tr -d '[:space:]' < "${'$'}base/VERSION" 2>/dev/null || true)
          [ -n "${'$'}version" ] && printf '%s\n' "${'$'}version" || printf '%s\n' unknown
        }
        find_panel_workdir() {
          base="${'$'}1"
          for candidate in "${'$'}base/services/panel" "${'$'}base/hiddify-panel" "${'$'}base"; do
            if [ -d "${'$'}candidate" ]; then printf '%s\n' "${'$'}candidate"; return 0; fi
          done
          return 1
        }
        find_apply_script() {
          base="${'$'}1"
          for candidate in "${'$'}base/scripts/apply_configs.sh" "${'$'}base/apply_configs.sh"; do
            if [ -f "${'$'}candidate" ]; then printf '%s\n' "${'$'}candidate"; return 0; fi
          done
          return 1
        }
        download_release_bootstrap() {
          destination="${'$'}1"
          for source in \
            https://raw.githubusercontent.com/hiddify/Hiddify-Manager/refs/heads/main/common/download.sh \
            https://raw.githubusercontent.com/hiddify/Hiddify-Manager/refs/heads/main/scripts/common/download.sh; do
            if curl -fsSL "${'$'}source" -o "${'$'}destination.tmp" &&
               grep -Eq 'hiddify_installer[.]sh|scripts/common/download[.]sh' "${'$'}destination.tmp"; then
              mv -f "${'$'}destination.tmp" "${'$'}destination"
              chmod 700 "${'$'}destination"
              return 0
            fi
          done
          rm -f "${'$'}destination.tmp"
          echo 'The official Hiddify release bootstrap could not be downloaded.' >&2
          return 1
        }
        restart_hiddify_runtime() {
          base="${'$'}1"
          if command -v hiddify >/dev/null 2>&1 && [ -f "${'$'}base/scripts/restart.sh" ]; then
            hiddify restart
          elif [ -f "${'$'}base/scripts/restart.sh" ]; then
            bash "${'$'}base/scripts/restart.sh"
          elif [ -f "${'$'}base/restart.sh" ]; then
            bash "${'$'}base/restart.sh"
          else
            systemctl restart hiddify-panel
          fi
        }
    """.trimIndent()
}
