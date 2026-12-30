pub mod actions;
pub mod apps;
pub mod commands;
pub mod grid;
pub mod model;

pub use model::{DeckIntent, DeckStateResponse, InstalledApp};

use crate::pc_settings::{default_deck_profiles, DeckPage, DeckProfile, PcSettings};

#[derive(Debug, Clone)]
struct HistoryEntry {
    active_profile: String,
    active_page_id: String,
    profiles: Vec<DeckProfile>,
    power_actions_enabled: bool,
    confirm_power: bool,
}

#[derive(Debug, Default)]
pub struct DeckHistory {
    undo_stack: Vec<HistoryEntry>,
    redo_stack: Vec<HistoryEntry>,
    pub active_page_id: String,
}

impl DeckHistory {
    pub fn can_undo(&self) -> bool {
        !self.undo_stack.is_empty()
    }

    pub fn can_redo(&self) -> bool {
        !self.redo_stack.is_empty()
    }

    fn snapshot(settings: &PcSettings, active_page_id: &str) -> HistoryEntry {
        HistoryEntry {
            active_profile: settings.active_profile.clone(),
            active_page_id: active_page_id.to_string(),
            profiles: settings.deck_profiles.clone(),
            power_actions_enabled: settings.deck_power_actions_enabled,
            confirm_power: settings.deck_confirm_power,
        }
    }

    fn push_snapshot(&mut self, snapshot: HistoryEntry) {
        self.undo_stack.push(snapshot);
        if self.undo_stack.len() > 60 {
            let excess = self.undo_stack.len() - 60;
            self.undo_stack.drain(0..excess);
        }
        self.redo_stack.clear();
    }

    fn push_undo(&mut self, settings: &PcSettings) {
        let snap = Self::snapshot(settings, &self.active_page_id);
        self.push_snapshot(snap);
    }
}

pub fn ensure_valid_state(settings: &mut PcSettings, history: &mut DeckHistory) {
    if settings.deck_profiles.is_empty() {
        settings.deck_profiles = default_deck_profiles();
    }
    grid::normalize_profiles(&mut settings.deck_profiles);

    if !settings
        .deck_profiles
        .iter()
        .any(|p| p.name == settings.active_profile)
    {
        settings.active_profile = settings.deck_profiles[0].name.clone();
    }

    let prof = settings
        .deck_profiles
        .iter()
        .find(|p| p.name == settings.active_profile)
        .unwrap_or(&settings.deck_profiles[0]);

    if !prof.pages.iter().any(|pg| pg.id == history.active_page_id) {
        history.active_page_id = prof.pages[0].id.clone();
    }
}

pub fn build_state_response(
    settings: &PcSettings,
    history: &DeckHistory,
    last_sync_ms: u64,
    page_full: bool,
) -> DeckStateResponse {
    DeckStateResponse {
        active_profile: settings.active_profile.clone(),
        active_page_id: history.active_page_id.clone(),
        profiles: settings.deck_profiles.clone(),
        power_actions_enabled: settings.deck_power_actions_enabled,
        confirm_power: settings.deck_confirm_power,
        can_undo: history.can_undo(),
        can_redo: history.can_redo(),
        last_sync_ms,
        page_full,
    }
}

/// Prepares a privacy-minimized phone-safe copy of `DeckProfile`s:
/// - downscales app icons to 36x36 PNG
/// - strips `steps` and sensitive `target` values (webhook URLs, shell commands, full paths/usernames)
/// - retains only the bare exe stem for `open_app` so the phone's running-window indicator keeps working.
pub fn profiles_for_phone_sync(profiles: &[DeckProfile]) -> Vec<DeckProfile> {
    profiles
        .iter()
        .map(|prof| DeckProfile {
            id: prof.id.clone(),
            name: prof.name.clone(),
            pages: prof
                .pages
                .iter()
                .map(|pg| DeckPage {
                    id: pg.id.clone(),
                    name: pg.name.clone(),
                    grid_cols: pg.grid_cols,
                    buttons: pg
                        .buttons
                        .iter()
                        .map(|b| {
                            let mut cloned = b.clone();
                            cloned.steps.clear();
                            if cloned.action == "open_app"
                                && !cloned
                                    .target
                                    .trim()
                                    .to_ascii_lowercase()
                                    .starts_with(r"shell:appsfolder\")
                            {
                                cloned.target = std::path::Path::new(cloned.target.trim())
                                    .file_stem()
                                    .and_then(|s| s.to_str())
                                    .unwrap_or("")
                                    .to_string();
                            } else {
                                cloned.target.clear();
                            }
                            if !cloned.icon_data_url.is_empty() {
                                cloned.icon_data_url =
                                    apps::downscale_icon_for_phone(&cloned.icon_data_url);
                            }
                            cloned
                        })
                        .collect(),
                })
                .collect(),
        })
        .collect()
}

pub fn apply_intent(
    settings: &mut PcSettings,
    history: &mut DeckHistory,
    intent: DeckIntent,
) -> Result<bool, String> {
    ensure_valid_state(settings, history);

    match intent {
        DeckIntent::SelectProfile { profile_name } => {
            let prof = settings
                .deck_profiles
                .iter()
                .find(|p| p.name == profile_name)
                .ok_or_else(|| format!("Profile '{profile_name}' not found"))?;
            settings.active_profile = prof.name.clone();
            history.active_page_id = prof.pages.first().map(|pg| pg.id.clone()).unwrap_or_default();
            Ok(false)
        }
        DeckIntent::AddProfile { name } => {
            let clean = name.trim().to_string();
            if clean.is_empty() {
                return Err("Profile name cannot be empty".into());
            }
            if settings
                .deck_profiles
                .iter()
                .any(|p| p.name.eq_ignore_ascii_case(&clean))
            {
                return Err(format!("Profile '{clean}' already exists"));
            }
            history.push_undo(settings);
            let pg_id = grid::make_uid("page");
            settings.deck_profiles.push(DeckProfile {
                id: grid::make_uid("prof"),
                name: clean.clone(),
                pages: vec![DeckPage {
                    id: pg_id.clone(),
                    name: "Page 1".into(),
                    buttons: Vec::new(), // Blank page stays blank
                    grid_cols: grid::GRID_COLS as u8,
                }],
            });
            settings.active_profile = clean;
            history.active_page_id = pg_id;
            Ok(false)
        }
        DeckIntent::RenameProfile { profile_id, name } => {
            let clean = name.trim().to_string();
            if clean.is_empty() {
                return Err("Profile name cannot be empty".into());
            }
            if settings
                .deck_profiles
                .iter()
                .any(|p| p.id != profile_id && p.name.eq_ignore_ascii_case(&clean))
            {
                return Err(format!("Profile '{clean}' already exists"));
            }
            history.push_undo(settings);
            let prof = settings
                .deck_profiles
                .iter_mut()
                .find(|p| p.id == profile_id)
                .ok_or_else(|| "Profile not found".to_string())?;
            let was_active = settings.active_profile == prof.name;
            prof.name = clean.clone();
            if was_active {
                settings.active_profile = clean;
            }
            Ok(false)
        }
        DeckIntent::DuplicateProfile { profile_id } => {
            let orig = settings
                .deck_profiles
                .iter()
                .find(|p| p.id == profile_id)
                .cloned()
                .ok_or_else(|| "Profile not found".to_string())?;
            history.push_undo(settings);
            let mut copy = orig;
            copy.id = grid::make_uid("prof");
            copy.name = format!("{} Copy", copy.name);
            for pg in &mut copy.pages {
                pg.id = grid::make_uid("page");
                for b in &mut pg.buttons {
                    b.id = grid::make_uid("btn");
                }
            }
            let first_pg = copy.pages[0].id.clone();
            let new_name = copy.name.clone();
            settings.deck_profiles.push(copy);
            settings.active_profile = new_name;
            history.active_page_id = first_pg;
            Ok(false)
        }
        DeckIntent::DeleteProfile { profile_id } => {
            if settings.deck_profiles.len() <= 1 {
                return Err("Cannot delete the last remaining profile".into());
            }
            let is_home_profile = settings
                .deck_profiles
                .first()
                .map(|p| p.id == profile_id)
                .unwrap_or(false)
                || settings
                    .deck_profiles
                    .iter()
                    .any(|p| p.id == profile_id && p.name.eq_ignore_ascii_case("home"));
            if is_home_profile {
                return Err("Cannot delete the Home profile".into());
            }
            history.push_undo(settings);
            settings.deck_profiles.retain(|p| p.id != profile_id);
            ensure_valid_state(settings, history);
            Ok(false)
        }
        DeckIntent::SelectPage { page_id } => {
            let prof = active_profile_mut(settings)?;
            if !prof.pages.iter().any(|pg| pg.id == page_id) {
                return Err("Page not found".into());
            }
            history.active_page_id = page_id;
            Ok(false)
        }
        DeckIntent::AddPage => {
            history.push_undo(settings);
            let prof = active_profile_mut(settings)?;
            let new_pg = DeckPage {
                id: grid::make_uid("page"),
                name: format!("Page {}", prof.pages.len() + 1),
                buttons: Vec::new(), // Blank page stays blank
                grid_cols: grid::GRID_COLS as u8,
            };
            history.active_page_id = new_pg.id.clone();
            prof.pages.push(new_pg);
            Ok(false)
        }
        DeckIntent::DeletePage { page_id } => {
            let prof = active_profile_mut(settings)?;
            if prof.pages.len() <= 1 {
                return Err("Cannot delete the last page in a profile".into());
            }
            history.push_undo(settings);
            let prof = active_profile_mut(settings)?;
            prof.pages.retain(|pg| pg.id != page_id);
            ensure_valid_state(settings, history);
            Ok(false)
        }
        DeckIntent::ClearPage { page_id } => {
            history.push_undo(settings);
            let page = find_page_mut(settings, &page_id)?;
            page.buttons.clear();
            Ok(false)
        }
        DeckIntent::ResetDefaults => {
            history.push_undo(settings);
            settings.deck_profiles = default_deck_profiles();
            settings.active_profile = settings.deck_profiles[0].name.clone();
            history.active_page_id = settings.deck_profiles[0].pages[0].id.clone();
            Ok(false)
        }
        DeckIntent::AddTile {
            page_id,
            button,
            col,
            row,
        } => {
            let snapshot = DeckHistory::snapshot(settings, &history.active_page_id);
            let page = find_page_mut(settings, &page_id)?;
            match grid::place_button(page, button, col, row) {
                Ok(_) => {
                    history.push_snapshot(snapshot);
                    Ok(false)
                }
                Err(e) if e == "PAGE_FULL" => Ok(true),
                Err(e) => Err(e),
            }
        }
        DeckIntent::MoveTile {
            page_id,
            button_id,
            col,
            row,
        } => {
            let snapshot = DeckHistory::snapshot(settings, &history.active_page_id);
            let page = find_page_mut(settings, &page_id)?;
            grid::move_button(page, &button_id, col, row)?;
            history.push_snapshot(snapshot);
            Ok(false)
        }
        DeckIntent::SwapTiles {
            page_id,
            source_id,
            target_id,
        } => {
            let snapshot = DeckHistory::snapshot(settings, &history.active_page_id);
            let page = find_page_mut(settings, &page_id)?;
            grid::swap_buttons(page, &source_id, &target_id)?;
            history.push_snapshot(snapshot);
            Ok(false)
        }
        DeckIntent::ResizeTile {
            page_id,
            button_id,
            col_span,
            row_span,
        } => {
            let snapshot = DeckHistory::snapshot(settings, &history.active_page_id);
            let page = find_page_mut(settings, &page_id)?;
            grid::resize_button(page, &button_id, col_span, row_span)?;
            history.push_snapshot(snapshot);
            Ok(false)
        }
        DeckIntent::UpdateTile {
            page_id,
            button_id,
            name,
            icon,
            size,
            target,
            icon_data_url,
            steps,
            link_type,
            toggle_mode,
            hold_to_confirm,
        } => {
            let snapshot = DeckHistory::snapshot(settings, &history.active_page_id);
            let page = find_page_mut(settings, &page_id)?;
            if let Some(ref new_size) = size {
                let (cs, rs) = grid::parse_size(new_size);
                grid::resize_button(page, &button_id, cs, rs)?;
            }
            let btn = page
                .buttons
                .iter_mut()
                .find(|b| b.id == button_id)
                .ok_or_else(|| "Tile not found".to_string())?;
            if let Some(n) = name {
                btn.name = n;
            }
            if let Some(ic) = icon {
                btn.icon = ic;
            }
            if let Some(t) = target {
                btn.target = t;
            }
            if let Some(url) = icon_data_url {
                btn.icon_data_url = url;
            }
            if let Some(st) = steps {
                btn.steps = st;
            }
            if let Some(lt) = link_type {
                btn.link_type = lt;
            }
            if let Some(tm) = toggle_mode {
                btn.toggle_mode = tm;
            }
            if let Some(hc) = hold_to_confirm {
                btn.hold_to_confirm = hc;
            }
            history.push_snapshot(snapshot);
            Ok(false)
        }
        DeckIntent::DuplicateTile { page_id, button_id } => {
            let snapshot = DeckHistory::snapshot(settings, &history.active_page_id);
            let page = find_page_mut(settings, &page_id)?;
            match grid::duplicate_button(page, &button_id) {
                Ok(_) => {
                    history.push_snapshot(snapshot);
                    Ok(false)
                }
                Err(e) if e == "PAGE_FULL" => Ok(true),
                Err(e) => Err(e),
            }
        }
        DeckIntent::MoveTileToPage {
            from_page_id,
            to_page_id,
            button_id,
        } => {
            let snapshot = DeckHistory::snapshot(settings, &history.active_page_id);
            let prof = active_profile_mut(settings)?;
            let src_idx = prof
                .pages
                .iter()
                .position(|p| p.id == from_page_id)
                .ok_or_else(|| "Source page not found".to_string())?;
            let tile_pos = prof.pages[src_idx]
                .buttons
                .iter()
                .position(|b| b.id == button_id)
                .ok_or_else(|| "Tile not found".to_string())?;
            let mut tile = prof.pages[src_idx].buttons[tile_pos].clone();

            let dst_id = if let Some(tid) = to_page_id {
                tid
            } else {
                let new_pg = DeckPage {
                    id: grid::make_uid("page"),
                    name: format!("Page {}", prof.pages.len() + 1),
                    buttons: Vec::new(),
                    grid_cols: grid::GRID_COLS as u8,
                };
                let id = new_pg.id.clone();
                prof.pages.push(new_pg);
                id
            };

            let dst_idx = prof
                .pages
                .iter()
                .position(|p| p.id == dst_id)
                .ok_or_else(|| "Destination page not found".to_string())?;

            let (cs, rs) = grid::parse_size(&tile.size);
            let Some((c, r, acs, ars)) =
                grid::find_first_free_slot(&prof.pages[dst_idx].buttons, cs, rs)
            else {
                return Err("Destination page is full".into());
            };

            prof.pages[src_idx].buttons.remove(tile_pos);
            tile.col = c;
            tile.row = r;
            tile.size = grid::format_size(acs, ars);
            prof.pages[dst_idx].buttons.push(tile);
            history.active_page_id = dst_id;
            history.push_snapshot(snapshot);
            Ok(false)
        }
        DeckIntent::RemoveTile { page_id, button_id } => {
            let snapshot = DeckHistory::snapshot(settings, &history.active_page_id);
            let page = find_page_mut(settings, &page_id)?;
            grid::remove_button(page, &button_id)?;
            history.push_snapshot(snapshot);
            Ok(false)
        }
        DeckIntent::SetPowerSafety {
            power_actions_enabled,
            confirm_power,
        } => {
            settings.deck_power_actions_enabled = power_actions_enabled;
            settings.deck_confirm_power = confirm_power;
            Ok(false)
        }
    }
}

pub fn undo(settings: &mut PcSettings, history: &mut DeckHistory) -> Result<(), String> {
    let prev = history
        .undo_stack
        .pop()
        .ok_or_else(|| "Nothing to undo".to_string())?;
    history
        .redo_stack
        .push(DeckHistory::snapshot(settings, &history.active_page_id));
    settings.active_profile = prev.active_profile;
    settings.deck_profiles = prev.profiles;
    settings.deck_power_actions_enabled = prev.power_actions_enabled;
    settings.deck_confirm_power = prev.confirm_power;
    history.active_page_id = prev.active_page_id;
    Ok(())
}

pub fn redo(settings: &mut PcSettings, history: &mut DeckHistory) -> Result<(), String> {
    let next = history
        .redo_stack
        .pop()
        .ok_or_else(|| "Nothing to redo".to_string())?;
    history
        .undo_stack
        .push(DeckHistory::snapshot(settings, &history.active_page_id));
    settings.active_profile = next.active_profile;
    settings.deck_profiles = next.profiles;
    settings.deck_power_actions_enabled = next.power_actions_enabled;
    settings.deck_confirm_power = next.confirm_power;
    history.active_page_id = next.active_page_id;
    Ok(())
}

fn active_profile_mut(settings: &mut PcSettings) -> Result<&mut DeckProfile, String> {
    let active = settings.active_profile.clone();
    settings
        .deck_profiles
        .iter_mut()
        .find(|p| p.name == active)
        .ok_or_else(|| "Active profile not found".to_string())
}

fn find_page_mut<'a>(
    settings: &'a mut PcSettings,
    page_id: &str,
) -> Result<&'a mut DeckPage, String> {
    let prof = active_profile_mut(settings)?;
    prof.pages
        .iter_mut()
        .find(|pg| pg.id == page_id)
        .ok_or_else(|| "Deck page not found".to_string())
}
