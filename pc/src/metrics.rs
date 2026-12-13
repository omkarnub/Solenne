use serde::Serialize;
use std::time::Instant;
use windows::Win32::Foundation::FILETIME;
use windows::Win32::System::ProcessStatus::{K32GetProcessMemoryInfo, PROCESS_MEMORY_COUNTERS};
use windows::Win32::System::Threading::{GetCurrentProcess, GetProcessTimes};

#[derive(Debug, Clone, Serialize)]
pub struct ResourcePoint {
    pub cpu_pct: f32,
    pub ram_mb: f32,
}

#[derive(Debug, Clone, Serialize, Default)]
pub struct ResourceUsage {
    pub cpu_pct: f32,
    pub ram_mb: f32,
    pub history: Vec<ResourcePoint>,
}

fn filetime_to_u64(ft: FILETIME) -> u64 {
    ((ft.dwHighDateTime as u64) << 32) | (ft.dwLowDateTime as u64)
}

pub struct ProcessMetricsSampler {
    last_proc_ticks: u64,
    last_wall: Instant,
    num_cpus: f64,
    history: Vec<ResourcePoint>,
}

impl ProcessMetricsSampler {
    pub fn new() -> Self {
        let num_cpus = std::thread::available_parallelism()
            .map(|n| n.get() as f64)
            .unwrap_or(4.0)
            .max(1.0);
        let initial_ticks = Self::read_proc_ticks();
        Self {
            last_proc_ticks: initial_ticks,
            last_wall: Instant::now(),
            num_cpus,
            history: Vec::with_capacity(42),
        }
    }

    fn read_proc_ticks() -> u64 {
        unsafe {
            let handle = GetCurrentProcess();
            let mut creation = FILETIME::default();
            let mut exit = FILETIME::default();
            let mut kernel = FILETIME::default();
            let mut user = FILETIME::default();
            if GetProcessTimes(handle, &mut creation, &mut exit, &mut kernel, &mut user).is_ok() {
                filetime_to_u64(kernel).saturating_add(filetime_to_u64(user))
            } else {
                0
            }
        }
    }

    fn read_ram_mb() -> f32 {
        unsafe {
            let handle = GetCurrentProcess();
            let mut pmc = PROCESS_MEMORY_COUNTERS::default();
            let cb = std::mem::size_of::<PROCESS_MEMORY_COUNTERS>() as u32;
            if K32GetProcessMemoryInfo(handle, &mut pmc, cb).as_bool() {
                (pmc.WorkingSetSize as f64 / (1024.0 * 1024.0)) as f32
            } else {
                0.0
            }
        }
    }

    pub fn sample(&mut self) -> ResourceUsage {
        let now = Instant::now();
        let elapsed_secs = now.duration_since(self.last_wall).as_secs_f64().max(0.05);
        let proc_ticks = Self::read_proc_ticks();
        let delta_ticks = proc_ticks.saturating_sub(self.last_proc_ticks);
        self.last_proc_ticks = proc_ticks;
        self.last_wall = now;

        // 100-nanosecond intervals -> seconds
        let cpu_secs = (delta_ticks as f64) / 10_000_000.0;
        let cpu_pct = ((cpu_secs / (elapsed_secs * self.num_cpus)) * 100.0)
            .clamp(0.0, 100.0) as f32;
        let cpu_rounded = (cpu_pct * 10.0).round() / 10.0;
        let ram_mb = (Self::read_ram_mb() * 10.0).round() / 10.0;

        self.history.push(ResourcePoint {
            cpu_pct: cpu_rounded,
            ram_mb,
        });
        if self.history.len() > 40 {
            let excess = self.history.len() - 40;
            self.history.drain(0..excess);
        }

        ResourceUsage {
            cpu_pct: cpu_rounded,
            ram_mb,
            history: self.history.clone(),
        }
    }
}
