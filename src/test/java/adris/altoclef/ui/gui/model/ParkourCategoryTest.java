package adris.altoclef.ui.gui.model;

import org.junit.Test;

import java.io.InputStream;
import java.util.Properties;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

// every jump setting lands on the Parkour shelf of the settings tab, and each one has a description to show there
public class ParkourCategoryTest {

    private static final String[] JUMPS = {
            "allowParkour", "allowParkourAscend", "allowParkourPlace", "allowNeos", "allowMomentumJumps",
            "allowClimbJumps", "allowTungstenJumps", "sprintJumping", "headHitters", "tungstenPlannerBudget",
    };

    @Test
    public void everyJumpIsOnTheParkourShelf() throws Exception {
        Properties desc = new Properties();
        try (InputStream in = getClass().getResourceAsStream("/adris/altoclef/ui/gui/settings-descriptions.properties")) {
            desc.load(in);
        }
        assertTrue(SettingCategories.names().contains(SettingCategories.PARKOUR));
        for (String s : JUMPS) {
            assertEquals(s, SettingCategories.PARKOUR, SettingCategories.categoryOf(s));
            assertFalse(s + " has no description", desc.getProperty(s, "").isBlank());
        }
    }
}
