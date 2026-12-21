package ru.skyf.effects;

import org.bukkit.Material;
import org.bukkit.Particle;

public record Effect(String id, Part part, String name, Material icon, Particle particle,
                     Object data, int count, boolean locked) {}
