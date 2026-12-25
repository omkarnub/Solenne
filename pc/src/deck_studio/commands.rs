use crate::deck_studio::actions;
use crate::deck_studio::apps;
use crate::deck_studio::model::{DeckCatalogResponse, DeckIntent, DeckStateResponse, InstalledApp};
use crate::deck_studio::{build_state_response, ensure_valid_state, DeckHistory};
use crate::{build_deck_sync_msg, current_gui_from_state, push_log, AppState};
use std::sync::{Mutex, OnceLock};
use std::time::Instant;
use tauri::{AppHandle, Emitter, State};

static DECK_HISTORY: OnceLock<Mutex<DeckHistory>> = OnceLock::new();

fn history_lock() -> &'static Mutex<DeckHistory> {
    DECK_HISTORY.get_or_init(|| Mutex::new(DeckHistory::default()))
}

async fn save_and_broadcast_deck(
    app: &AppHandle,
    state: &State<'_, AppState>,
) -> Result<u64, String> {
    let started = Instant::now();
    let next = state
        .settings
        .read()
        .map_err(|_| "Failed to lock settings for save".to_string())?
        .clone();
    next.save();

    let deck_msg = build_deck_sync_msg(&next);
    {
        let mut snap = state.snapshot.write().await;
        snap.deck_sync = Some(deck_msg.clone());
    }
    let _ = state.broadcast_tx.send(deck_msg);

    let gui = current_gui_from_state(state).await;
    let _ = app.emit("solenne://state", gui);

    Ok(started.elapsed().as_millis().max(1) as u64)
}

#[tauri::command]
pub async fn deck_get_state(state: State<'_, AppState>) -> Result<DeckStateResponse, String> {
    let mut settings = state
        .settings
        .write()
        .map_err(|_| "Failed to lock settings".to_string())?;
    let mut hist = history_lock()
        .lock()
        .map_err(|_| "Failed to lock deck history".to_string())?;
    ensure_valid_state(&mut settings, &mut hist);
    Ok(build_state_response(&settings, &hist, 0, false))
}

#[tauri::command]
pub fn deck_get_catalog() -> Result<DeckCatalogResponse, String> {
    Ok(actions::build_catalog())
}

#[tauri::command]
pub async fn deck_apply_intent(
    intent: DeckIntent,
    app: AppHandle,
    state: State<'_, AppState>,
) -> Result<DeckStateResponse, String> {
    let page_full = {
        let mut settings = state
            .settings
            .write()
            .map_err(|_| "Failed to lock settings".to_string())?;
        let mut hist = history_lock()
            .lock()
            .map_err(|_| "Failed to lock deck history".to_string())?;
        crate::deck_studio::apply_intent(&mut settings, &mut hist, intent)?
    };

    let sync_ms = if page_full {
        0
    } else {
        save_and_broadcast_deck(&app, &state).await?
    };

    let settings = state
        .settings
        .read()
        .map_err(|_| "Failed to read settings".to_string())?;
    let hist = history_lock()
        .lock()
        .map_err(|_| "Failed to read deck history".to_string())?;
    Ok(build_state_response(&settings, &hist, sync_ms, page_full))
}

#[tauri::command]
pub async fn deck_undo(
    app: AppHandle,
    state: State<'_, AppState>,
) -> Result<DeckStateResponse, String> {
    {
        let mut settings = state
            .settings
            .write()
            .map_err(|_| "Failed to lock settings".to_string())?;
        let mut hist = history_lock()
            .lock()
            .map_err(|_| "Failed to lock deck history".to_string())?;
        crate::deck_studio::undo(&mut settings, &mut hist)?;
    }

    let sync_ms = save_and_broadcast_deck(&app, &state).await?;
    let settings = state
        .settings
        .read()
        .map_err(|_| "Failed to read settings".to_string())?;
    let hist = history_lock()
        .lock()
        .map_err(|_| "Failed to read deck history".to_string())?;
    Ok(build_state_response(&settings, &hist, sync_ms, false))
}

#[tauri::command]
pub async fn deck_redo(
    app: AppHandle,
    state: State<'_, AppState>,
) -> Result<DeckStateResponse, String> {
    {
        let mut settings = state
            .settings
            .write()
            .map_err(|_| "Failed to lock settings".to_string())?;
        let mut hist = history_lock()
            .lock()
            .map_err(|_| "Failed to lock deck history".to_string())?;
        crate::deck_studio::redo(&mut settings, &mut hist)?;
    }

    let sync_ms = save_and_broadcast_deck(&app, &state).await?;
    let settings = state
        .settings
        .read()
        .map_err(|_| "Failed to read settings".to_string())?;
    let hist = history_lock()
        .lock()
        .map_err(|_| "Failed to read deck history".to_string())?;
    Ok(build_state_response(&settings, &hist, sync_ms, false))
}

#[tauri::command]
pub async fn deck_test_tile(
    button_id: String,
    confirmed: Option<bool>,
    app: AppHandle,
    state: State<'_, AppState>,
) -> Result<String, String> {
    let cur = state
        .settings
        .read()
        .map_err(|_| "Failed to read settings".to_string())?
        .clone();
    let res = actions::execute_button(
        &button_id,
        actions::TriggerOrigin::PcLocal,
        confirmed.unwrap_or(false),
        false,
        &cur,
        state.audio_cmd_tx.clone(),
    )
    .await;
    match res {
        Ok(msg) => {
            push_log(&state.logs, "info", msg.clone());
            let gui = current_gui_from_state(&state).await;
            let _ = app.emit("solenne://state", gui);
            Ok(msg)
        }
        Err(err) => {
            push_log(&state.logs, "warn", err.clone());
            let gui = current_gui_from_state(&state).await;
            let _ = app.emit("solenne://state", gui);
            Err(err)
        }
    }
}

#[tauri::command]
pub async fn deck_list_apps(force_refresh: Option<bool>) -> Result<Vec<InstalledApp>, String> {
    let force = force_refresh.unwrap_or(false);
    tokio::task::spawn_blocking(move || apps::scan_installed_apps(force))
        .await
        .map_err(|e| format!("App scan task failed: {e}"))?
}

#[tauri::command]
pub async fn deck_browse_path(kind: String) -> Result<Option<String>, String> {
    tokio::task::spawn_blocking(move || apps::browse_path_native(&kind))
        .await
        .map_err(|e| format!("Browse dialog task failed: {e}"))?
}
