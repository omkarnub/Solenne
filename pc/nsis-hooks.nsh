!macro NSIS_HOOK_POSTUNINSTALL
  ; Clean up Solenne Windows Firewall rule (best-effort if elevated)
  nsExec::ExecToLog '"$SYSDIR\netsh.exe" advfirewall firewall delete rule name="Solenne PC Companion"'

  ; Remove Solenne Windows auto-start registry entry
  DeleteRegValue HKCU "Software\Microsoft\Windows\CurrentVersion\Run" "Solenne"

  ; Wipe all local and roaming AppData directories (settings, paired keys, custom faces/fonts, WebView2 data)
  RMDir /r "$LOCALAPPDATA\Solenne"
  RMDir /r "$LOCALAPPDATA\com.solenne.pc"
  RMDir /r "$APPDATA\Solenne"
  RMDir /r "$APPDATA\com.solenne.pc"
!macroend
