package com.liansishen.numen.api.agent.skill;

import java.nio.file.Path;

public record SkillInfo(String name, String description, String content, Path location) {}
