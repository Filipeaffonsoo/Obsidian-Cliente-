package net.kdt.pojavlaunch.fragments;

import static net.kdt.pojavlaunch.Tools.openPath;
import static net.kdt.pojavlaunch.Tools.shareLog;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.View;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.Toast;
import android.view.ViewGroup;
import android.content.SharedPreferences;
import net.kdt.pojavlaunch.prefs.LauncherPreferences;

import androidx.activity.result.ActivityResultLauncher;
import androidx.appcompat.app.AlertDialog;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.kdt.mcgui.ProgressLayout;
import com.kdt.mcgui.mcVersionSpinner;

import net.kdt.pojavlaunch.CustomControlsActivity;
import net.kdt.pojavlaunch.R;

import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.contracts.OpenDocumentWithExtension;
import net.kdt.pojavlaunch.extra.ExtraConstants;
import net.kdt.pojavlaunch.extra.ExtraCore;
import net.kdt.pojavlaunch.instances.Instance;
import net.kdt.pojavlaunch.instances.Instances;
import net.kdt.pojavlaunch.obsidian.ObsidianCore;
import net.kdt.pojavlaunch.prefs.screens.LauncherPreferenceFragment;
import net.kdt.pojavlaunch.progresskeeper.ProgressKeeper;
import net.kdt.pojavlaunch.utils.FileUtils;
import net.kdt.pojavlaunch.utils.jre.GameRunner;

import java.io.File;

public class MainMenuFragment extends Fragment {
    public static final String TAG = "MainMenuFragment";

    private mcVersionSpinner mVersionSpinner;

    private final ActivityResultLauncher<Object> mModInstallerLauncher =
            registerForActivityResult(new OpenDocumentWithExtension("jar"), (data)->{
                if(data != null) Tools.launchModInstaller(requireContext(), data);
            });

    public MainMenuFragment(){
        super(R.layout.fragment_launcher);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        Button mNavPlayButton = view.findViewById(R.id.nav_play_button);
        Button mNavVersionsButton = view.findViewById(R.id.nav_versions_button);
        Button mNavControlsButton = view.findViewById(R.id.nav_controls_button);
        Button mNavSettingsButton = view.findViewById(R.id.nav_settings_button);
        Button mOpenDirectoryButton = view.findViewById(R.id.open_files_button);
        Button mModsButton = view.findViewById(R.id.mods_button);

        ImageButton mEditProfileButton = view.findViewById(R.id.edit_profile_button);
        Button mPlayButton = view.findViewById(R.id.play_button);
        mPlayButton.setText("\u25B6   JOGAR");
        mPlayButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        mVersionSpinner = view.findViewById(R.id.mc_version_spinner);

        mNavPlayButton.setOnClickListener(v -> mPlayButton.performClick());
        mNavVersionsButton.setOnClickListener(v -> mVersionSpinner.performClick());
        mNavControlsButton.setOnClickListener(v -> startActivity(new Intent(requireContext(), CustomControlsActivity.class)));
        mNavSettingsButton.setOnClickListener(v -> Tools.swapFragment(requireActivity(), LauncherPreferenceFragment.class, "SETTINGS_FRAGMENT", null));
        mEditProfileButton.setOnClickListener(v -> mVersionSpinner.openProfileEditor(requireActivity()));

        mPlayButton.setOnClickListener(v -> {
        Instance instance = Instances.loadSelectedInstance();
        File gamedir = instance.getGameDirectory();

        if (GameRunner.hasVkMod(gamedir)) {
            new AlertDialog.Builder(requireContext())
            .setTitle(R.string.vk_mod_title)
            .setMessage(R.string.vk_mod_message)
            .setPositiveButton(R.string.continue_button, (d, w) -> {
                ExtraCore.setValue(ExtraConstants.LAUNCH_GAME, true);
            })
            .show();
        } else if (GameRunner.hasReplay(gamedir) && GameRunner.hasFfmpeg(requireContext())) {
          new AlertDialog.Builder(requireContext())
            .setTitle(R.string.no_ffmpeg_title)
            .setMessage(R.string.no_ffmpeg_message)
            .setPositiveButton(R.string.install_button, (d, w) -> {
             Tools.openURL(requireActivity(), "https://github.com/MojoLauncher/FFmpegPlugin/releases");
    })
    .setNegativeButton(R.string.continue_button, (d, w) -> {
        ExtraCore.setValue(ExtraConstants.LAUNCH_GAME, true);
    })
    .show();
        } else {
        ExtraCore.setValue(ExtraConstants.LAUNCH_GAME, true);
        }
        });


        mOpenDirectoryButton.setOnClickListener((v)-> openGameDirectory(v.getContext()));

        // Obsidian Cliente: MODS button only on modded instances
        Instance selected = Instances.loadSelectedInstance();
        String vid = (selected != null && selected.versionId != null) ? selected.versionId.toLowerCase() : "";
        boolean modded = vid.contains("fabric") || vid.contains("forge") || vid.contains("quilt") || vid.contains("neoforge");
        mModsButton.setVisibility(modded ? View.VISIBLE : View.GONE);
        View.OnClickListener openMods = (v)-> Tools.swapFragment(requireActivity(), SearchModFragment.class, SearchModFragment.TAG, null);
        mModsButton.setOnClickListener(openMods);
        Button tabMods = view.findViewById(R.id.tab_mods_button);
        tabMods.setVisibility(modded ? View.VISIBLE : View.GONE);
        tabMods.setOnClickListener(openMods);
        view.findViewById(R.id.tab_opt_button).setOnClickListener(v -> showOptimizationDialog());
        applySavedLayout(view);
        View editLayout = view.findViewById(R.id.edit_layout_button);
        if (editLayout != null) editLayout.setOnClickListener(v -> showLayoutEditor(view));


    }

    // Obsidian Cliente: otimizacao calculada pelo nucleo Rust.
    private void showOptimizationDialog() {
        Context context = requireContext();
        ObsidianCore.Recommendation rec = ObsidianCore.recommend(context);
        int score = ObsidianCore.lightnessScore(rec);
        String message = "Pro teu aparelho o nucleo Rust recomenda:\n\n"
                + "• Distancia de renderizacao: " + rec.renderDistance + " chunks\n"
                + "• Resolucao: " + rec.resolutionPercent + "%\n"
                + "• RAM do jogo: " + rec.ramAllocMb + " MB\n"
                + "• Graficos: " + (rec.graphicsMode == 1 ? "Bonitos" : "Rapidos") + "\n"
                + "• FPS alvo: " + rec.targetFps + "\n"
                + "• Nota de leveza: " + score + "/100\n\n"
                + "Aplicar no options.txt da instancia selecionada?";
        new AlertDialog.Builder(context)
                .setTitle("Otimizacao (nucleo Rust)")
                .setMessage(message)
                .setPositiveButton("Aplicar", (d, w) -> {
                    Instance instance = Instances.loadSelectedInstance();
                    boolean ok = instance != null
                            && ObsidianCore.applyToOptions(instance.getGameDirectory(), rec);
                    Toast.makeText(context,
                            ok ? "Otimizacao aplicada! Abre o jogo pra testar."
                                    : "Nao consegui aplicar na instancia.",
                            Toast.LENGTH_LONG).show();
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void openGameDirectory(Context context) {
        Instance instance = Instances.loadSelectedInstance();
        if(instance == null) {
            Toast.makeText(context, R.string.no_instance, Toast.LENGTH_LONG).show();
            return;
        }
        File gameDirectory = instance.getGameDirectory();
        if(FileUtils.ensureDirectorySilently(gameDirectory)) {
            openPath(context, gameDirectory, false);
        }else {
            Toast.makeText(context, R.string.gamedir_open_failed, Toast.LENGTH_LONG).show();
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        ExtraCore.setValue(ExtraConstants.REFRESH_ACCOUNT_SPINNER, true);
    }

    private void runInstallerWithConfirmation() {
        if(!ProgressLayout.ensureNoOngoingTasks(requireContext())) return;
        mModInstallerLauncher.launch(null);
    }

    // Obsidian Cliente 4.0: editor de layout da tela principal.
    // Ele pode mover a barra lateral (esquerda/direita) e reordenar os
    // blocos (hero, versao+JOGAR, abas). Salvo nas preferencias.
    private static final String[] LAYOUT_BLOCKS = {"hero", "version", "tabs"};

    private void applySavedLayout(View root) {
        try {
            SharedPreferences prefs = LauncherPreferences.DEFAULT_PREF;
            if (prefs == null) return;
            ViewGroup main = root.findViewById(R.id.fragment_menu_main);
            View sidebar = root.findViewById(R.id.sidebar_container);
            View content = root.findViewById(R.id.content_container);
            if (main != null && sidebar != null && content != null) {
                boolean right = prefs.getBoolean("obsidian_layout_sidebar_right", false);
                main.removeView(sidebar);
                main.addView(sidebar, right ? main.getChildCount() : 0);
            }
            if (content instanceof ViewGroup) {
                String order = prefs.getString("obsidian_layout_order", "hero,version,tabs");
                ViewGroup cg = (ViewGroup) content;
                java.util.Map<String, View> blocks = new java.util.HashMap<>();
                blocks.put("hero", root.findViewById(R.id.hero_card));
                blocks.put("version", root.findViewById(R.id.version_play_row));
                blocks.put("tabs", root.findViewById(R.id.tabs_row));
                for (View b : blocks.values()) if (b != null) cg.removeView(b);
                java.util.Set<String> added = new java.util.HashSet<>();
                for (String key : order.split(",")) {
                    View b = blocks.get(key.trim());
                    if (b != null && added.add(key.trim())) cg.addView(b);
                }
                for (String key : LAYOUT_BLOCKS) {
                    View b = blocks.get(key);
                    if (b != null && added.add(key)) cg.addView(b);
                }
            }
        } catch (Throwable ignored) {
            // layout nunca pode quebrar a tela principal
        }
    }

    private void showLayoutEditor(View root) {
        SharedPreferences prefs = LauncherPreferences.DEFAULT_PREF;
        if (prefs == null) return;
        String[] items = {
                "Barra lateral: esquerda/direita",
                "Subir bloco do titulo (hero)",
                "Descer bloco do titulo (hero)",
                "Subir versao + JOGAR",
                "Descer versao + JOGAR",
                "Subir abas (Mods/Otimizacao)",
                "Descer abas (Mods/Otimizacao)",
                "Restaurar layout padrao"
        };
        new AlertDialog.Builder(requireContext())
                .setTitle("Editar layout")
                .setItems(items, (dialog, which) -> {
                    if (which == 0) {
                        boolean right = prefs.getBoolean("obsidian_layout_sidebar_right", false);
                        prefs.edit().putBoolean("obsidian_layout_sidebar_right", !right).apply();
                    } else if (which == 7) {
                        prefs.edit().remove("obsidian_layout_sidebar_right")
                                .remove("obsidian_layout_order").apply();
                    } else {
                        String block = LAYOUT_BLOCKS[(which - 1) / 2];
                        int dir = ((which - 1) % 2 == 0) ? -1 : 1;
                        java.util.List<String> order = new java.util.ArrayList<>(
                                java.util.Arrays.asList(prefs.getString(
                                        "obsidian_layout_order", "hero,version,tabs").split(",")));
                        int i = order.indexOf(block);
                        int j = i + dir;
                        if (i >= 0 && j >= 0 && j < order.size()) {
                            java.util.Collections.swap(order, i, j);
                            prefs.edit().putString("obsidian_layout_order",
                                    String.join(",", order)).apply();
                        }
                    }
                    applySavedLayout(root);
                    Toast.makeText(requireContext(), "Layout atualizado", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Fechar", null)
                .show();
    }
}
