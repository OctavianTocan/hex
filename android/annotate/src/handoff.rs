//! What `sketch` and `autocrop` ask of the desktop's settings: a phone has none of them.

pub const AGENT_CONTEXT: &str = "agentContext";

#[derive(Default)]
pub struct EngineConfig {
    pub autocrop: Option<serde_json::Value>,
}

impl EngineConfig {
    pub fn experiment(&self, _name: &str) -> bool {
        false
    }
}

pub fn engine_config() -> EngineConfig {
    EngineConfig::default()
}
