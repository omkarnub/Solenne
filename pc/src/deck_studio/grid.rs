use crate::pc_settings::{DeckButton, DeckPage, DeckProfile};
use std::time::{SystemTime, UNIX_EPOCH};

pub const GRID_COLS: i32 = 8;
pub const GRID_ROWS: i32 = 3;

pub fn make_uid(prefix: &str) -> String {
    let nanos = SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_nanos())
        .unwrap_or(0);
    let r: u32 = rand::random();
    format!("{prefix}-{:x}-{:x}", nanos & 0xFFFF_FFFF, r & 0xFFFF)
}

pub fn parse_size(size: &str) -> (i32, i32) {
    let lower = size.trim().to_lowercase();
    if let Some((a, b)) = lower.split_once('x') {
        let cs = a.trim().parse::<i32>().unwrap_or(1).clamp(1, GRID_COLS);
        let rs = b.trim().parse::<i32>().unwrap_or(1).clamp(1, GRID_ROWS);
        return (cs, rs);
    }
    (1, 1)
}

pub fn format_size(cs: i32, rs: i32) -> String {
    format!("{}x{}", cs.clamp(1, GRID_COLS), rs.clamp(1, GRID_ROWS))
}

pub fn can_place(
    buttons: &[DeckButton],
    col: i32,
    row: i32,
    cs: i32,
    rs: i32,
    ignore_id: Option<&str>,
) -> bool {
    if col < 0 || row < 0 || cs < 1 || rs < 1 {
        return false;
    }
    let Some(col_end) = col.checked_add(cs) else { return false; };
    let Some(row_end) = row.checked_add(rs) else { return false; };
    if col_end > GRID_COLS || row_end > GRID_ROWS {
        return false;
    }
    for b in buttons {
        if let Some(ig) = ignore_id {
            if b.id == ig {
                continue;
            }
        }
        if b.col < 0 || b.row < 0 {
            continue;
        }
        let (bcs, brs) = parse_size(&b.size);
        let Some(bcol_end) = b.col.checked_add(bcs) else { continue; };
        let Some(brow_end) = b.row.checked_add(brs) else { continue; };
        let ox = col < bcol_end && col_end > b.col;
        let oy = row < brow_end && row_end > b.row;
        if ox && oy {
            return false;
        }
    }
    true
}

pub fn find_first_free_slot(
    buttons: &[DeckButton],
    want_cs: i32,
    want_rs: i32,
) -> Option<(i32, i32, i32, i32)> {
    let cs = want_cs.clamp(1, GRID_COLS);
    let rs = want_rs.clamp(1, GRID_ROWS);

    for r in 0..=(GRID_ROWS - rs) {
        for c in 0..=(GRID_COLS - cs) {
            if can_place(buttons, c, r, cs, rs, None) {
                return Some((c, r, cs, rs));
            }
        }
    }
    // For non-square tiles (like sliders), try rotated orientation if requested doesn't fit
    if cs != rs && rs <= GRID_COLS && cs <= GRID_ROWS {
        for r in 0..=(GRID_ROWS - cs) {
            for c in 0..=(GRID_COLS - rs) {
                if can_place(buttons, c, r, rs, cs, None) {
                    return Some((c, r, rs, cs));
                }
            }
        }
    }
    // Fallback to 1x1 if larger tile doesn't fit
    if cs > 1 || rs > 1 {
        for r in 0..GRID_ROWS {
            for c in 0..GRID_COLS {
                if can_place(buttons, c, r, 1, 1, None) {
                    return Some((c, r, 1, 1));
                }
            }
        }
    }
    None
}

/// Migrates legacy buttons with col/row == -1 or overlapping coordinates onto valid slots.
/// Blank pages stay strictly blank; never auto-injects buttons.
pub fn normalize_page(page: &mut DeckPage) {
    // Losslessly upgrade legacy 4-column pages to 8-column square grid:
    // each old 1x1 rectangle becomes a 2x1 tile at col * 2 so existing layouts stay identical.
    let upgrade_from_4 = page.grid_cols == 0 || page.grid_cols == 4;
    if upgrade_from_4 {
        for btn in page.buttons.iter_mut() {
            if btn.col >= 0 && btn.col < GRID_COLS {
                let (cs, rs) = parse_size(&btn.size);
                btn.col = btn.col.saturating_mul(2);
                btn.size = format_size(cs.saturating_mul(2), rs);
            }
        }
        page.grid_cols = GRID_COLS as u8;
    }

    let mut placed: Vec<DeckButton> = Vec::with_capacity(page.buttons.len());
    for mut btn in page.buttons.drain(..) {
        let (cs, rs) = parse_size(&btn.size);
        if btn.col >= 0
            && btn.row >= 0
            && can_place(&placed, btn.col, btn.row, cs, rs, None)
        {
            btn.size = format_size(cs, rs);
            placed.push(btn);
        } else if let Some((c, r, acs, ars)) = find_first_free_slot(&placed, cs, rs) {
            btn.col = c;
            btn.row = r;
            btn.size = format_size(acs, ars);
            placed.push(btn);
        }
    }
    page.buttons = placed;
}

pub fn normalize_profiles(profiles: &mut [DeckProfile]) {
    for prof in profiles.iter_mut() {
        if prof.pages.is_empty() {
            prof.pages.push(DeckPage {
                id: make_uid("page"),
                name: "Page 1".into(),
                buttons: Vec::new(),
                grid_cols: GRID_COLS as u8,
            });
        }
        for page in prof.pages.iter_mut() {
            normalize_page(page);
        }
    }
}

pub fn place_button(
    page: &mut DeckPage,
    mut button: DeckButton,
    requested_col: Option<i32>,
    requested_row: Option<i32>,
) -> Result<DeckButton, String> {
    if button.id.trim().is_empty() {
        button.id = make_uid("btn");
    }
    let (want_cs, want_rs) = parse_size(&button.size);

    if let (Some(c), Some(r)) = (requested_col, requested_row) {
        if can_place(&page.buttons, c, r, want_cs, want_rs, None) {
            button.col = c;
            button.row = r;
            button.size = format_size(want_cs, want_rs);
            page.buttons.push(button.clone());
            return Ok(button);
        }
        if can_place(&page.buttons, c, r, 1, 1, None) {
            button.col = c;
            button.row = r;
            button.size = "1x1".into();
            page.buttons.push(button.clone());
            return Ok(button);
        }
        if find_first_free_slot(&page.buttons, 1, 1).is_none() {
            return Err("PAGE_FULL".into());
        }
        return Err("Target slot is occupied — drop on an empty cell or onto a tile to swap".into());
    }

    let Some((c, r, cs, rs)) = find_first_free_slot(&page.buttons, want_cs, want_rs) else {
        return Err("PAGE_FULL".into());
    };
    button.col = c;
    button.row = r;
    button.size = format_size(cs, rs);
    page.buttons.push(button.clone());
    Ok(button)
}

pub fn move_button(page: &mut DeckPage, button_id: &str, col: i32, row: i32) -> Result<(), String> {
    let idx = page
        .buttons
        .iter()
        .position(|b| b.id == button_id)
        .ok_or_else(|| "Tile not found".to_string())?;
    let (cs, rs) = parse_size(&page.buttons[idx].size);
    let clamped_col = col.clamp(0, GRID_COLS - cs);
    let clamped_row = row.clamp(0, GRID_ROWS - rs);
    if !can_place(&page.buttons, clamped_col, clamped_row, cs, rs, Some(button_id)) {
        return Err("Cannot move tile — destination overlaps another tile".into());
    }
    page.buttons[idx].col = clamped_col;
    page.buttons[idx].row = clamped_row;
    Ok(())
}

pub fn swap_buttons(page: &mut DeckPage, source_id: &str, target_id: &str) -> Result<(), String> {
    if source_id == target_id {
        return Ok(());
    }
    let s_idx = page
        .buttons
        .iter()
        .position(|b| b.id == source_id)
        .ok_or_else(|| "Source tile not found".to_string())?;
    let t_idx = page
        .buttons
        .iter()
        .position(|b| b.id == target_id)
        .ok_or_else(|| "Target tile not found".to_string())?;

    let s_col = page.buttons[s_idx].col;
    let s_row = page.buttons[s_idx].row;
    let s_size = page.buttons[s_idx].size.clone();

    let t_col = page.buttons[t_idx].col;
    let t_row = page.buttons[t_idx].row;
    let t_size = page.buttons[t_idx].size.clone();

    // Swap footprints cleanly so neither tile can ever collide with neighbors
    page.buttons[s_idx].col = t_col;
    page.buttons[s_idx].row = t_row;
    page.buttons[t_idx].col = s_col;
    page.buttons[t_idx].row = s_row;
    if s_size != t_size {
        page.buttons[s_idx].size = t_size;
        page.buttons[t_idx].size = s_size;
    }
    Ok(())
}

pub fn resize_button(
    page: &mut DeckPage,
    button_id: &str,
    col_span: i32,
    row_span: i32,
) -> Result<(), String> {
    let idx = page
        .buttons
        .iter()
        .position(|b| b.id == button_id)
        .ok_or_else(|| "Tile not found".to_string())?;
    let col = page.buttons[idx].col;
    let row = page.buttons[idx].row;
    let cs = col_span.clamp(1, GRID_COLS - col);
    let rs = row_span.clamp(1, GRID_ROWS - row);

    if !can_place(&page.buttons, col, row, cs, rs, Some(button_id)) {
        return Err("Cannot resize — footprint overlaps another tile".into());
    }
    page.buttons[idx].size = format_size(cs, rs);
    Ok(())
}

pub fn duplicate_button(page: &mut DeckPage, button_id: &str) -> Result<DeckButton, String> {
    let orig = page
        .buttons
        .iter()
        .find(|b| b.id == button_id)
        .cloned()
        .ok_or_else(|| "Tile not found".to_string())?;
    let mut copy = orig;
    copy.id = make_uid("btn");
    place_button(page, copy, None, None)
}

pub fn remove_button(page: &mut DeckPage, button_id: &str) -> Result<(), String> {
    let before = page.buttons.len();
    page.buttons.retain(|b| b.id != button_id);
    if page.buttons.len() == before {
        return Err("Tile not found".into());
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::deck_studio::{DeckHistory, DeckIntent};
    use crate::pc_settings::PcSettings;

    fn sample_btn(id: &str, size: &str, action: &str) -> DeckButton {
        DeckButton {
            id: id.into(),
            name: id.into(),
            icon: "spark".into(),
            color: "neutral".into(),
            size: size.into(),
            action: action.into(),
            target: String::new(),
            col: -1,
            row: -1,
            icon_data_url: String::new(),
            steps: Vec::new(),
            link_type: String::new(),
            toggle_mode: String::new(),
            hold_to_confirm: false,
        }
    }

    #[test]
    fn test_placement_and_full_page_and_blank_page() {
        let mut page = DeckPage {
            id: "p1".into(),
            name: "Page 1".into(),
            buttons: Vec::new(),
            grid_cols: GRID_COLS as u8,
        };
        // Blank page stays blank on normalize
        normalize_page(&mut page);
        assert!(page.buttons.is_empty());

        // Fill all 24 cells
        for i in 0..24 {
            let res = place_button(&mut page, sample_btn(&format!("b{i}"), "1x1", "mute_audio"), None, None);
            assert!(res.is_ok(), "button {i} should fit");
        }
        assert_eq!(page.buttons.len(), 24);

        // 25th button must fail with PAGE_FULL (never silently drop or overwrite)
        let overflow = place_button(&mut page, sample_btn("b24", "1x1", "mute_audio"), None, None);
        assert_eq!(overflow.unwrap_err(), "PAGE_FULL");
        assert_eq!(page.buttons.len(), 24);
    }

    #[test]
    fn test_resize_and_collision() {
        let mut page = DeckPage {
            id: "p1".into(),
            name: "Page 1".into(),
            buttons: Vec::new(),
            grid_cols: GRID_COLS as u8,
        };
        let b1 = place_button(&mut page, sample_btn("slider", "1x2", "widget_volume"), Some(0), Some(0)).unwrap();
        let _b2 = place_button(&mut page, sample_btn("blocker", "1x1", "mute_audio"), Some(2), Some(0)).unwrap();

        // Resizing slider to 2x1 (horizontal) fits without hitting col 2
        assert!(resize_button(&mut page, &b1.id, 2, 1).is_ok());
        assert_eq!(page.buttons[0].size, "2x1");

        // Resizing slider to 3x1 collides with blocker at (2,0)
        assert!(resize_button(&mut page, &b1.id, 3, 1).is_err());
        assert_eq!(page.buttons[0].size, "2x1");

        // Resizing slider to 1x3 (tall vertical) succeeds
        assert!(resize_button(&mut page, &b1.id, 1, 3).is_ok());
        assert_eq!(page.buttons[0].size, "1x3");
    }

    #[test]
    fn test_move_and_swap() {
        let mut page = DeckPage {
            id: "p1".into(),
            name: "Page 1".into(),
            buttons: Vec::new(),
            grid_cols: GRID_COLS as u8,
        };
        let a = place_button(&mut page, sample_btn("a", "1x1", "mute_audio"), Some(0), Some(0)).unwrap();
        let b = place_button(&mut page, sample_btn("b", "1x1", "mic_mute"), Some(1), Some(0)).unwrap();

        assert!(move_button(&mut page, &a.id, 3, 2).is_ok());
        assert_eq!((page.buttons[0].col, page.buttons[0].row), (3, 2));

        assert!(swap_buttons(&mut page, &a.id, &b.id).is_ok());
        assert_eq!((page.buttons[0].col, page.buttons[0].row), (1, 0));
        assert_eq!((page.buttons[1].col, page.buttons[1].row), (3, 2));
    }

    #[test]
    fn test_undo_and_redo_history() {
        let mut settings = PcSettings::default();
        let mut hist = DeckHistory::default();
        let page_id = settings.deck_profiles[0].pages[0].id.clone();
        let orig_count = settings.deck_profiles[0].pages[0].buttons.len();

        let r1 = crate::deck_studio::apply_intent(
            &mut settings,
            &mut hist,
            DeckIntent::ClearPage { page_id: page_id.clone() },
        );
        assert!(r1.is_ok());
        assert_eq!(settings.deck_profiles[0].pages[0].buttons.len(), 0);
        assert!(hist.can_undo());

        assert!(crate::deck_studio::undo(&mut settings, &mut hist).is_ok());
        assert_eq!(settings.deck_profiles[0].pages[0].buttons.len(), orig_count);
        assert!(hist.can_redo());

        assert!(crate::deck_studio::redo(&mut settings, &mut hist).is_ok());
        assert_eq!(settings.deck_profiles[0].pages[0].buttons.len(), 0);
    }

    #[test]
    fn test_load_old_settings_file_migration() {
        // Simulates a legacy pc_settings.json before icon_data_url, steps, link_type, or explicit col/row existed
        let legacy_json = r#"{
            "active_profile": "Legacy",
            "deck_profiles": [{
                "id": "p-old",
                "name": "Legacy",
                "pages": [{
                    "id": "pg-old",
                    "name": "Page 1",
                    "buttons": [
                        { "id": "b1", "name": "Mute", "action": "mute_audio" },
                        { "id": "b2", "name": "Vol", "size": "2x1", "action": "widget_volume" }
                    ]
                }]
            }]
        }"#;

        let mut parsed: PcSettings = serde_json::from_str(legacy_json)
            .expect("legacy pc_settings.json must deserialize cleanly");
        assert_eq!(parsed.deck_profiles.len(), 1);
        assert_eq!(parsed.deck_profiles[0].pages[0].buttons[0].col, -1);
        assert!(parsed.deck_profiles[0].pages[0].buttons[0].icon_data_url.is_empty());
        assert!(parsed.deck_profiles[0].pages[0].buttons[0].steps.is_empty());

        normalize_profiles(&mut parsed.deck_profiles);
        let btns = &parsed.deck_profiles[0].pages[0].buttons;
        assert_eq!((btns[0].col, btns[0].row), (0, 0));
        assert_eq!((btns[1].col, btns[1].row), (1, 0));
    }
}
