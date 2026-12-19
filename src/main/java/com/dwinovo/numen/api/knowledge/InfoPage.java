package com.dwinovo.numen.api.knowledge;

import java.util.List;
import java.util.Optional;

import com.dwinovo.numen.api.sdk.Doc;

@Doc("What is known about an item.")
public record InfoPage(
    @Doc("The game's own facts about the item; only the game's own lookup gives them.") Optional<ItemFacts> facts,
    @Doc("Descriptions: what the item is for, as the modpack or the mod wrote them.") List<String> notes) {}
