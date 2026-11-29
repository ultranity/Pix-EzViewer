import com.google.android.material.color.utilities.DynamicScheme;
import com.google.android.material.color.utilities.Hct;
import com.google.android.material.color.utilities.SchemeTonalSpot;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.ToIntFunction;

public final class ColorThemeGenerator {
    private record Preset(String name, int seed) {}

    private record Role(String attribute, ToIntFunction<DynamicScheme> color) {}

    private static final List<Preset> PRESETS = List.of(
            new Preset("primary", 0xff39bae8),
            new Preset("blue", 0xff64b5f6),
            new Preset("pink", 0xfffb739a),
            new Preset("miku", 0xff20c5a7),
            new Preset("purple", 0xffba68c8),
            new Preset("cyan", 0xff4dd0e1),
            new Preset("green", 0xff81c784),
            new Preset("indigo", 0xff7986cb),
            new Preset("red", 0xfff44336),
            new Preset("now", 0xff81c0bb),
            new Preset("primary1", 0xffe91e63),
            new Preset("primary2", 0xff9c27b0),
            new Preset("primary3", 0xff673ab7),
            new Preset("primary4", 0xff3f51b5),
            new Preset("primary5", 0xff2196f3),
            new Preset("primary6", 0xff03a9f4),
            new Preset("primary7", 0xff00bcd4),
            new Preset("primary8", 0xff009688),
            new Preset("primary9", 0xff4caf50),
            new Preset("primary10", 0xff8bc34a),
            new Preset("primary11", 0xffcddc39),
            new Preset("primary12", 0xffffeb3b),
            new Preset("primary13", 0xffffc107),
            new Preset("primary14", 0xffff9800),
            new Preset("primary15", 0xffff5722),
            new Preset("primary16", 0xff795548),
            new Preset("primary17", 0xff9e9e9e),
            new Preset("primary18", 0xff607d8b),
            new Preset("primary19", 0xffffffff),
            new Preset("primary20", 0xff000000)
    );

    private static final List<Role> ROLES = List.of(
            new Role("colorPrimary", DynamicScheme::getPrimary),
            new Role("colorOnPrimary", DynamicScheme::getOnPrimary),
            new Role("colorPrimaryContainer", DynamicScheme::getPrimaryContainer),
            new Role("colorOnPrimaryContainer", DynamicScheme::getOnPrimaryContainer),
            new Role("colorPrimaryFixed", DynamicScheme::getPrimaryFixed),
            new Role("colorPrimaryFixedDim", DynamicScheme::getPrimaryFixedDim),
            new Role("colorOnPrimaryFixed", DynamicScheme::getOnPrimaryFixed),
            new Role("colorOnPrimaryFixedVariant", DynamicScheme::getOnPrimaryFixedVariant),
            new Role("colorSecondary", DynamicScheme::getSecondary),
            new Role("colorOnSecondary", DynamicScheme::getOnSecondary),
            new Role("colorSecondaryContainer", DynamicScheme::getSecondaryContainer),
            new Role("colorOnSecondaryContainer", DynamicScheme::getOnSecondaryContainer),
            new Role("colorSecondaryFixed", DynamicScheme::getSecondaryFixed),
            new Role("colorSecondaryFixedDim", DynamicScheme::getSecondaryFixedDim),
            new Role("colorOnSecondaryFixed", DynamicScheme::getOnSecondaryFixed),
            new Role("colorOnSecondaryFixedVariant", DynamicScheme::getOnSecondaryFixedVariant),
            new Role("colorTertiary", DynamicScheme::getTertiary),
            new Role("colorOnTertiary", DynamicScheme::getOnTertiary),
            new Role("colorTertiaryContainer", DynamicScheme::getTertiaryContainer),
            new Role("colorOnTertiaryContainer", DynamicScheme::getOnTertiaryContainer),
            new Role("colorTertiaryFixed", DynamicScheme::getTertiaryFixed),
            new Role("colorTertiaryFixedDim", DynamicScheme::getTertiaryFixedDim),
            new Role("colorOnTertiaryFixed", DynamicScheme::getOnTertiaryFixed),
            new Role("colorOnTertiaryFixedVariant", DynamicScheme::getOnTertiaryFixedVariant),
            new Role("colorError", DynamicScheme::getError),
            new Role("colorOnError", DynamicScheme::getOnError),
            new Role("colorErrorContainer", DynamicScheme::getErrorContainer),
            new Role("colorOnErrorContainer", DynamicScheme::getOnErrorContainer),
            new Role("android:colorBackground", DynamicScheme::getBackground),
            new Role("colorOnBackground", DynamicScheme::getOnBackground),
            new Role("colorSurface", DynamicScheme::getSurface),
            new Role("colorOnSurface", DynamicScheme::getOnSurface),
            new Role("colorSurfaceVariant", DynamicScheme::getSurfaceVariant),
            new Role("colorOnSurfaceVariant", DynamicScheme::getOnSurfaceVariant),
            new Role("colorOutline", DynamicScheme::getOutline),
            new Role("colorOutlineVariant", DynamicScheme::getOutlineVariant),
            new Role("colorSurfaceInverse", DynamicScheme::getInverseSurface),
            new Role("colorOnSurfaceInverse", DynamicScheme::getInverseOnSurface),
            new Role("colorPrimaryInverse", DynamicScheme::getInversePrimary),
            new Role("colorSurfaceDim", DynamicScheme::getSurfaceDim),
            new Role("colorSurfaceBright", DynamicScheme::getSurfaceBright),
            new Role("colorSurfaceContainerLowest", DynamicScheme::getSurfaceContainerLowest),
            new Role("colorSurfaceContainerLow", DynamicScheme::getSurfaceContainerLow),
            new Role("colorSurfaceContainer", DynamicScheme::getSurfaceContainer),
            new Role("colorSurfaceContainerHigh", DynamicScheme::getSurfaceContainerHigh),
            new Role("colorSurfaceContainerHighest", DynamicScheme::getSurfaceContainerHighest)
    );

    private ColorThemeGenerator() {}

    public static void main(String[] args) throws IOException {
        if (args.length != 1) {
            throw new IllegalArgumentException("Usage: ColorThemeGenerator <app/src/main/res>");
        }
        Path resources = Path.of(args[0]);
        Files.createDirectories(resources.resolve("values"));
        Files.createDirectories(resources.resolve("values-night"));
        write(resources.resolve("values/theme_colors.xml"), false);
        write(resources.resolve("values-night/theme_colors.xml"), true);
    }

    private static void write(Path file, boolean dark) throws IOException {
        StringBuilder xml = new StringBuilder(
                "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n"
                        + "<!-- Generated from Material Color Utilities by scripts/generate-color-themes.sh. Do not edit by hand. -->\n"
                        + "<resources>\n"
        );
        for (Preset preset : PRESETS) {
            DynamicScheme scheme = new SchemeTonalSpot(Hct.fromInt(preset.seed()), dark, 0.0);
            for (Role role : ROLES) {
                xml.append("    <color name=\"theme_")
                        .append(preset.name())
                        .append('_')
                        .append(resourceName(role.attribute()))
                        .append("\">#")
                        .append(String.format("%08X", role.color().applyAsInt(scheme)))
                        .append("</color>\n");
            }
            if (!dark) {
                xml.append("    <style name=\"ThemeOverlay.PixEz.Color.")
                        .append(preset.name())
                        .append("\" parent=\"\">\n");
                for (Role role : ROLES) {
                    xml.append("        <item name=\"")
                            .append(role.attribute())
                            .append("\">@color/theme_")
                            .append(preset.name())
                            .append('_')
                            .append(resourceName(role.attribute()))
                            .append("</item>\n");
                }
                xml.append("    </style>\n");
            }
        }
        xml.append("</resources>\n");
        Files.writeString(file, xml);
    }

    private static String resourceName(String attribute) {
        StringBuilder name = new StringBuilder();
        for (char character : attribute.replace("android:", "").toCharArray()) {
            if (Character.isUpperCase(character)) {
                name.append('_').append(Character.toLowerCase(character));
            } else {
                name.append(character);
            }
        }
        return name.toString();
    }
}
