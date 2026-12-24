use crate::pc_settings::{DeckButton, DeckProfile, MacroStep};
use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct InstalledApp {
    pub name: String,
    pub aumid: String,
    pub target: String,
    pub icon_data_url: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CatalogItem {
    pub id: String,
    pub label: String,
    pub icon: String,
    pub action: String,
    pub size: String,
    pub meta: String,
    #[serde(default)]
    pub target: String,
    #[serde(default)]
    pub steps: Vec<MacroStep>,
    #[serde(default)]
    pub link_type: String,
    #[serde(default)]
    pub toggle_mode: String,
    #[serde(default)]
    pub hold_to_confirm: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CatalogGroup {
    pub group: String,
    pub items: Vec<CatalogItem>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct DeckCatalogResponse {
    pub controls: Vec<CatalogGroup>,
    pub shortcut_presets: Vec<CatalogItem>,
    pub macro_step_options: Vec<MacroStep>,
    pub icon_names: Vec<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct DeckStateResponse {
    pub active_profile: String,
    pub active_page_id: String,
    pub profiles: Vec<DeckProfile>,
    pub power_actions_enabled: bool,
    pub confirm_power: bool,
    pub can_undo: bool,
    pub can_redo: bool,
    pub last_sync_ms: u64,
    pub page_full: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(tag = "type", rename_all = "snake_case")]
pub enum DeckIntent {
    SelectProfile {
        profile_name: String,
    },
    AddProfile {
        name: String,
    },
    RenameProfile {
        profile_id: String,
        name: String,
    },
    DuplicateProfile {
        profile_id: String,
    },
    DeleteProfile {
        profile_id: String,
    },
    SelectPage {
        page_id: String,
    },
    AddPage,
    DeletePage {
        page_id: String,
    },
    ClearPage {
        page_id: String,
    },
    ResetDefaults,
    AddTile {
        page_id: String,
        button: DeckButton,
        col: Option<i32>,
        row: Option<i32>,
    },
    MoveTile {
        page_id: String,
        button_id: String,
        col: i32,
        row: i32,
    },
    SwapTiles {
        page_id: String,
        source_id: String,
        target_id: String,
    },
    ResizeTile {
        page_id: String,
        button_id: String,
        col_span: i32,
        row_span: i32,
    },
    UpdateTile {
        page_id: String,
        button_id: String,
        name: Option<String>,
        icon: Option<String>,
        size: Option<String>,
        target: Option<String>,
        icon_data_url: Option<String>,
        steps: Option<Vec<MacroStep>>,
        link_type: Option<String>,
        #[serde(default)]
        toggle_mode: Option<String>,
        #[serde(default)]
        hold_to_confirm: Option<bool>,
    },
    DuplicateTile {
        page_id: String,
        button_id: String,
    },
    MoveTileToPage {
        from_page_id: String,
        to_page_id: Option<String>, // None = create a new blank page
        button_id: String,
    },
    RemoveTile {
        page_id: String,
        button_id: String,
    },
    SetPowerSafety {
        power_actions_enabled: bool,
        confirm_power: bool,
    },
}
