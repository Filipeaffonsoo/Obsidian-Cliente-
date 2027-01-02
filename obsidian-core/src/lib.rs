//! Nucleo Rust do Obsidian Cliente.
//!
//! O que ele faz: calcula a recomendacao de otimizacao (distancia de
//! renderizacao, resolucao, RAM alocada, graficos, FPS alvo), da uma nota
//! de leveza para uma configuracao e valida o conteudo de um options.txt.
//!
//! O que ele NAO faz: nao transforma o Minecraft em Rust e nao aumenta FPS
//! por si so. Quem roda o jogo continua sendo o motor Java do Pojav; este
//! nucleo so escolhe/aplica os ajustes certos pro aparelho.

use std::ffi::CStr;
use std::os::raw::{c_char, c_int, c_longlong, c_void};

/// Recomendacao de otimizacao para um aparelho.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct Recommendation {
    /// Distancia de renderizacao em chunks.
    pub render_distance: i32,
    /// Escala de resolucao em porcentagem (50-100).
    pub resolution_percent: i32,
    /// RAM para alocar pra JVM, em MB.
    pub ram_alloc_mb: i32,
    /// 0 = graficos rapidos (Fast), 1 = bonitos (Fancy).
    pub graphics_mode: i32,
    /// FPS alvo (maxFps do options.txt).
    pub target_fps: i32,
}

/// Escolhe o preset pelo total de RAM do aparelho e numero de nucleos.
/// Pensado pra celular fraco primeiro: 4 GB cai no preset leve
/// (4 chunks, 60% de resolucao, 1024 MB pra JVM).
pub fn recommend(total_ram_mb: i32, cpu_cores: i32) -> Recommendation {
    let mut rec = if total_ram_mb <= 4500 {
        Recommendation {
            render_distance: 4,
            resolution_percent: 60,
            ram_alloc_mb: 1024,
            graphics_mode: 0,
            target_fps: 60,
        }
    } else if total_ram_mb <= 6500 {
        Recommendation {
            render_distance: 6,
            resolution_percent: 70,
            ram_alloc_mb: 2048,
            graphics_mode: 0,
            target_fps: 60,
        }
    } else if total_ram_mb <= 8500 {
        Recommendation {
            render_distance: 8,
            resolution_percent: 85,
            ram_alloc_mb: 3072,
            graphics_mode: 1,
            target_fps: 90,
        }
    } else {
        Recommendation {
            render_distance: 12,
            resolution_percent: 100,
            ram_alloc_mb: 4096,
            graphics_mode: 1,
            target_fps: 120,
        }
    };

    // Poucos nucleos: alivia um pouco mais.
    if cpu_cores > 0 && cpu_cores <= 4 {
        rec.render_distance = (rec.render_distance - 1).max(4);
        rec.resolution_percent = (rec.resolution_percent - 10).max(50);
    }

    // Nunca alocar mais da metade da RAM total pra JVM.
    if total_ram_mb > 0 {
        rec.ram_alloc_mb = rec.ram_alloc_mb.min(total_ram_mb / 2).max(512);
    }

    rec
}

/// Empacota a recomendacao num i64 pra atravessar o JNI sem array:
/// render(8 bits) | resolucao(8) | ram_alloc(16) | graficos(8) | fps(16).
pub fn pack(rec: &Recommendation) -> i64 {
    (rec.render_distance as i64 & 0xff)
        | ((rec.resolution_percent as i64 & 0xff) << 8)
        | ((rec.ram_alloc_mb as i64 & 0xffff) << 16)
        | ((rec.graphics_mode as i64 & 0xff) << 32)
        | ((rec.target_fps as i64 & 0xffff) << 40)
}

/// Nota de leveza 0-100 de uma configuracao: 100 = levissima.
/// Distancia de renderizacao e resolucao sao o que mais pesa.
pub fn lightness_score(
    ram_alloc_mb: i32,
    render_distance: i32,
    resolution_percent: i32,
    target_fps: i32,
) -> i32 {
    let mut score: f64 = 100.0;
    score -= ((render_distance - 4).max(0) as f64) * 3.0; // 12 chunks = -24
    score -= ((resolution_percent - 50).max(0) as f64) * 0.5; // 100% = -25
    score -= ((target_fps - 60).max(0) as f64) * 0.2; // 120 fps = -12
    if ram_alloc_mb > 2048 {
        score -= ((ram_alloc_mb - 2048) as f64) / 128.0;
    }
    score.clamp(0.0, 100.0) as i32
}

/// Valida o conteudo de um options.txt do Minecraft.
/// Retorna quantas linhas "chave:valor" validas existem, ou -1 se o
/// conteudo estiver vazio/ilegivel. Linhas em branco e comentarios (#)
/// sao ignorados; linha sem ':' ou com chave vazia conta como invalida
/// e faz o retorno ser o numero de validas mesmo assim (quem chama
/// decide se aceita).
pub fn validate_options(content: &str) -> i32 {
    if content.trim().is_empty() {
        return -1;
    }
    let mut valid = 0;
    for line in content.lines() {
        let line = line.trim();
        if line.is_empty() || line.starts_with('#') {
            continue;
        }
        if let Some((key, _value)) = line.split_once(':') {
            if !key.trim().is_empty() {
                valid += 1;
            }
        }
    }
    valid
}

// ---------------------------------------------------------------------------
// JNI minimo, sem crates externas (mesmo padrao do minecore anterior).
// Classe Java: net.kdt.pojavlaunch.obsidian.ObsidianCore
// ---------------------------------------------------------------------------

type JNIEnv = c_void;
type JClass = c_void;
type JString = c_void;

#[repr(C)]
struct JNINativeInterface {
    _reserved: [*const c_void; 4],
    // GetStringUTFChars = indice 169, ReleaseStringUTFChars = 170.
    _pad: [*const c_void; 165],
    get_string_utf_chars:
        unsafe extern "C" fn(*mut JNIEnv, *mut JString, *mut u8) -> *const c_char,
    release_string_utf_chars: unsafe extern "C" fn(*mut JNIEnv, *mut JString, *const c_char),
}

#[no_mangle]
pub extern "C" fn Java_net_kdt_pojavlaunch_obsidian_ObsidianCore_nativeRecommend(
    _env: *mut JNIEnv,
    _class: *mut JClass,
    total_ram_mb: c_int,
    cpu_cores: c_int,
) -> c_longlong {
    pack(&recommend(total_ram_mb, cpu_cores))
}

#[no_mangle]
pub extern "C" fn Java_net_kdt_pojavlaunch_obsidian_ObsidianCore_nativeLightnessScore(
    _env: *mut JNIEnv,
    _class: *mut JClass,
    ram_alloc_mb: c_int,
    render_distance: c_int,
    resolution_percent: c_int,
    target_fps: c_int,
) -> c_int {
    lightness_score(ram_alloc_mb, render_distance, resolution_percent, target_fps)
}

#[no_mangle]
pub unsafe extern "C" fn Java_net_kdt_pojavlaunch_obsidian_ObsidianCore_nativeValidateOptions(
    env: *mut JNIEnv,
    _class: *mut JClass,
    content: *mut JString,
) -> c_int {
    if env.is_null() || content.is_null() {
        return -1;
    }
    let table = *(env as *const *const JNINativeInterface);
    let chars = ((*table).get_string_utf_chars)(env, content, std::ptr::null_mut());
    if chars.is_null() {
        return -1;
    }
    let text = CStr::from_ptr(chars).to_string_lossy().into_owned();
    ((*table).release_string_utf_chars)(env, content, chars);
    validate_options(&text)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn moto_g05_4gb_cai_no_preset_leve() {
        // Moto G05: 4 GB de RAM, 8 nucleos.
        let rec = recommend(4096, 8);
        assert_eq!(rec.render_distance, 4);
        assert_eq!(rec.resolution_percent, 60);
        assert_eq!(rec.ram_alloc_mb, 1024);
        assert_eq!(rec.graphics_mode, 0);
        assert_eq!(rec.target_fps, 60);
    }

    #[test]
    fn aparelho_forte_libera_mais() {
        let rec = recommend(12288, 8);
        assert_eq!(rec.render_distance, 12);
        assert_eq!(rec.resolution_percent, 100);
        assert_eq!(rec.ram_alloc_mb, 4096);
        assert_eq!(rec.graphics_mode, 1);
    }

    #[test]
    fn poucos_nucleos_alivia() {
        let rec = recommend(6144, 4);
        assert_eq!(rec.render_distance, 5);
        assert_eq!(rec.resolution_percent, 60);
    }

    #[test]
    fn ram_alocada_nunca_passa_da_metade() {
        let rec = recommend(2048, 8);
        assert!(rec.ram_alloc_mb <= 1024);
        assert!(rec.ram_alloc_mb >= 512);
    }

    #[test]
    fn pack_e_desempacota() {
        let rec = recommend(4096, 8);
        let packed = pack(&rec);
        assert_eq!(packed & 0xff, 4);
        assert_eq!((packed >> 8) & 0xff, 60);
        assert_eq!((packed >> 16) & 0xffff, 1024);
        assert_eq!((packed >> 32) & 0xff, 0);
        assert_eq!((packed >> 40) & 0xffff, 60);
    }

    #[test]
    fn nota_de_leveza() {
        // Preset leve tem que ser bem mais leve que o forte.
        let leve = lightness_score(1024, 4, 60, 60);
        let pesado = lightness_score(4096, 12, 100, 120);
        assert!(leve > 85, "leve={leve}");
        assert!(pesado < 50, "pesado={pesado}");
        assert_eq!(lightness_score(1024, 4, 50, 60), 100);
    }

    #[test]
    fn valida_options() {
        let ok = "renderDistance:5\nmaxFps:60\nfancyGraphics:false\n";
        assert_eq!(validate_options(ok), 3);
        assert_eq!(validate_options(""), -1);
        assert_eq!(validate_options("   \n"), -1);
        let misto = "# comentario\n\nrenderDistance:5\nlinha-sem-dois-pontos\n:valor\n";
        assert_eq!(validate_options(misto), 1);
    }
}
