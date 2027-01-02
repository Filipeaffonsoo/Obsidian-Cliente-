# Obsidian Core (Rust)

Nucleo nativo em Rust do Obsidian Cliente. Ele calcula a recomendacao de
otimizacao pro aparelho (distancia de renderizacao, resolucao, RAM da JVM,
graficos, FPS alvo), da uma nota de leveza pra uma configuracao e valida
o `options.txt`.

Ele **nao** transforma o Minecraft em Rust nem aumenta FPS sozinho: quem
roda o jogo continua sendo o motor Java do Pojav. O nucleo so escolhe e
ajuda a aplicar os ajustes certos.

## Como compila

O APK compila o `.so` durante o build do Gradle (tarefa
`buildObsidianCore` em `app_pojavlauncher/build.gradle`, que roda no
GitHub Actions), com `cargo-ndk` para `arm64-v8a`, `armeabi-v7a` e
`x86_64`, colocando em `app_pojavlauncher/src/main/jniLibs/`. Se
cargo/NDK faltarem ou a lib nao entrar no APK, o launcher usa o mesmo
calculo em Java (`ObsidianCore.java`) e nao quebra.

## Testes

```sh
cargo test --manifest-path obsidian-core/Cargo.toml
```
