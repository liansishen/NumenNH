package com.liansishen.numen.api;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.Test;

import com.liansishen.numen.api.agent.request.SystemPromptComposer;
import com.liansishen.numen.api.agent.scope.Handle;
import com.liansishen.numen.api.agent.tool.ScriptTool;
import com.liansishen.numen.api.agent.tool.SkillTool;
import com.liansishen.numen.api.describe.Describer;
import com.liansishen.numen.api.describe.Descriptions;
import com.liansishen.numen.api.entity.StackLabel;
import com.liansishen.numen.api.seat.Catalog;
import com.liansishen.numen.plugins.nei.NeiSpec;
import com.liansishen.numen.script.ScriptType;
import com.liansishen.numen.shaded.gson.JsonParser;

/**
 * 针对 P0/P1 优化改造的核心纯 JUnit 单元测试。
 */
public class OptimizationUnitTest {

    @Test
    public void compactInventoryAnswersTrimVerboseFields() {
        Map<String, Object> bee = new LinkedHashMap<>();
        bee.put("forestry_bee_type", "princess");
        bee.put("forestry_analyzed", true);
        bee.put("forestry_species_id", "forestry.speciesImperial");
        bee.put("forestry_species_name", "Imperial");
        bee.put("forestry_pristine", true);
        bee.put("forestry_secondary_species_id", "forestry.speciesImperial");
        bee.put("forestry_pure_species", true);
        bee.put("forestry_generation", 9);
        bee.put("forestry_speed", 0.6);
        bee.put("forestry_lifespan", 20);
        bee.put("forestry_fertility", 2);
        bee.put("forestry_flower_type", "flowersVanilla");

        Map<String, Object> compactBee = StackLabel.compactAnswers(bee);
        assertTrue(compactBee.containsKey("forestry_species_id"));
        assertTrue(compactBee.containsKey("forestry_pure_species"));
        assertFalse(compactBee.containsKey("forestry_speed"));
        assertFalse(compactBee.containsKey("forestry_flower_type"));
        assertFalse(compactBee.containsKey("forestry_species_name"));

        Map<String, Object> seed = new LinkedHashMap<>();
        seed.put("cropsnh_analyzed", true);
        seed.put("cropsnh_crop_id", "cropsnh:stickyCane");
        seed.put("cropsnh_crop_name", "Sticky Cane");
        seed.put("cropsnh_tier", 4);
        seed.put("cropsnh_growth", 23);
        seed.put("cropsnh_gain", 15);
        seed.put("cropsnh_resistance", 16);
        seed.put("cropsnh_can_breed_on_sticks", true);

        Map<String, Object> compactSeed = StackLabel.compactAnswers(seed);
        assertEquals("cropsnh:stickyCane", compactSeed.get("cropsnh_crop_id"));
        assertEquals(23, compactSeed.get("cropsnh_growth"));
        assertFalse(compactSeed.containsKey("cropsnh_crop_name"));
        assertFalse(compactSeed.containsKey("cropsnh_tier"));

        Map<String, Object> scanned = new LinkedHashMap<>();
        scanned.put("tc_scanned", true);
        scanned.put("tc_aspects", Map.of("ignis", 3, "aer", 2));
        scanned.put("display", "Custom");
        Map<String, Object> compactScanned = StackLabel.compactAnswers(scanned);
        assertFalse(compactScanned.containsKey("tc_scanned"));
        assertFalse(compactScanned.containsKey("tc_aspects"));
        assertEquals("Custom", compactScanned.get("display"));
    }

    @Test
    public void externalGuideIsCompactAndMentionsSkillsAndApiSearch() {
        Catalog catalog = new Catalog(
            "1",
            List.of("minecraft", "tconstruct", "cropsnh", "forestry", "thaumcraft", "gregtech", "nei"),
            List.of());
        String skills = "Available skills:\n- tconstruct-guide: Smeltery\n- cropsnh-breeding: Crops";
        String ext = SystemPromptComposer.composeExternal("persona text ignored for brevity", catalog, skills);
        assertTrue("external guide should be well under 3000 chars, got " + ext.length(), ext.length() < 3000);
        assertTrue(ext.contains("Skill"));
        assertTrue(ext.contains("ApiSearch"));
        assertFalse(ext.contains("# Speaking"));
        assertFalse(ext.contains("# Contacts"));
        assertFalse(ext.contains("# Memory"));
    }

    @Test
    public void scriptToolAllowsOptionalDescriptionWithFallback() {
        ScriptTool.Program fromComment = ScriptTool.parse("{\"code\":\"-- Check smeltery\\nreturn 1\"}");
        assertEquals("Check smeltery", fromComment.description());

        ScriptTool.Program fromLine = ScriptTool.parse("{\"code\":\"return tconstruct.scan_smelteries()\"}");
        assertEquals("return tconstruct.scan_smelteries()", fromLine.description());

        ScriptTool.Program blankDesc = ScriptTool.parse("{\"code\":\"return 42\",\"description\":\"   \"}");
        assertEquals("return 42", blankDesc.description());

        try {
            ScriptTool.parse("{\"code\":\"return 1\",\"description\":123}");
            fail("expected non-string description to fail");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("description"));
        }
    }

    @Test
    public void neiSpecParsesAtMetaAndColonMeta() {
        NeiSpec.ParsedSpec atSpec = NeiSpec.parse("Thaumcraft:WandCasting@45", Optional.empty());
        assertFalse(atSpec.fluid());
        assertEquals("Thaumcraft:WandCasting", atSpec.registryId());
        assertEquals(45, atSpec.meta());
        assertTrue(atSpec.explicitMeta());

        NeiSpec.ParsedSpec colonSpec = NeiSpec.parse("gregtech:gt.metaitem.01:11035", Optional.empty());
        assertEquals("gregtech:gt.metaitem.01", colonSpec.registryId());
        assertEquals(11035, colonSpec.meta());
        assertTrue(colonSpec.explicitMeta());

        NeiSpec.ParsedSpec bare = NeiSpec.parse("minecraft:stone", Optional.empty());
        assertEquals("minecraft:stone", bare.registryId());
        assertEquals(0, bare.meta());
        assertFalse(bare.explicitMeta());
    }

    @Test
    public void describerFieldNamespaceFilterWorks() {
        Question<Describer<Object>> q = Question.of("test_opt_ns");
        Describer<Object> d1 = Describer.of("tconstruct", TconSample.class, (h, o) -> null);
        Describer<Object> d2 = Describer.of("forestry", ForSample.class, (h, o) -> null);
        Handle h1 = q.register("t", d1);
        Handle h2 = q.register("f", d2);

        assertEquals(2, Descriptions.declared(q).size());
        List<Describer.Field> onlyTcon = Descriptions.declaredForNamespace(q, "tconstruct");
        assertEquals(1, onlyTcon.size());
        assertEquals("tcon_dur", onlyTcon.get(0).name());
        assertEquals("tconstruct", onlyTcon.get(0).namespace());
        h1.close();
        h2.close();
    }

    @Test
    public void skillToolSupportsSkillAndNameAlias() {
        SkillTool tool = new SkillTool();
        assertEquals("cropsnh-breeding", tool.summary(JsonParser.parseString("{\"skill\":\"cropsnh-breeding\"}").getAsJsonObject()));
        assertEquals("cropsnh-breeding", tool.summary(JsonParser.parseString("{\"name\":\"cropsnh-breeding\"}").getAsJsonObject()));
        assertEquals("tconstruct-guide", tool.summary(JsonParser.parseString("{\"skill\":\"  \",\"name\":\"tconstruct-guide\"}").getAsJsonObject()));
        assertEquals("", tool.summary(JsonParser.parseString("{\"name\":[\"bad\"]}").getAsJsonObject()));
    }

    public record TconSample(Optional<Integer> tconDur) {}
    public record ForSample(Optional<String> forestryBee) {}
}
