package ru.skyf.effects;

import org.bukkit.Material;
import org.bukkit.Particle;

public record Effect(String id, Part part, Style style, String name, Material icon,
                     Particle.DustOptions main, Particle.DustOptions second, Particle spark, boolean locked) {}
