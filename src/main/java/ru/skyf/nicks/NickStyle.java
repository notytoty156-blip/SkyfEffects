package ru.skyf.nicks;

import org.bukkit.Material;

public record NickStyle(String id, Animator.Type type, String name, Material icon, int[] colors, boolean locked) {}
