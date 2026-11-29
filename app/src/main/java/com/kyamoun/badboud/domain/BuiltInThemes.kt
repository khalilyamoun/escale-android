package com.kyamoun.badboud.domain

object BuiltInThemes {
    private fun palette(dark: Boolean, background: String, surface: String, raised: String, outline: String,
                        text: String, muted: String, accent: String, onAccent: String): ThemeColors {
        return if (dark) ThemeColors(background, surface, raised, outline, text, muted, accent, onAccent,
            "#71CB7B", "#B6CA65", "#E8BC54", "#F59552", "#F16E71", "#FF989A", "#93959D", "#E2AD56")
        else ThemeColors(background, surface, raised, outline, text, muted, accent, onAccent,
            "#32803B", "#728329", "#977219", "#AB5419", "#B63842", "#AF2937", "#70717B")
    }

    val all = listOf(
        Theme("graphite", "Graphite", true,
            palette(true, "#17181A", "#202124", "#2B2C30", "#48494F", "#EBEBED", "#B2B3BA", "#2D5BE3", "#FFFFFF"),
            suggestions = SuggestionLayout(SuggestionPosition.Top)),
        Theme("paper", "Paper", false,
            palette(false, "#F9F9FA", "#FFFFFF", "#E9E9EB", "#CBCBD0", "#202124", "#56575F", "#304EAA", "#FFFFFF")),
        Theme("ink", "Ink", true,
            palette(true, "#000000", "#0B0B0D", "#19191C", "#35353C", "#F2F2F5", "#A5A5AD", "#AFC2FF", "#10121A"),
            ThemeShape(0), ThemeDensity.Compact, IconStyle.MonogramOutline, IconShape.Square, layout = Layout.Compact),
        Theme("slate", "Slate", true,
            palette(true, "#191C22", "#232831", "#303540", "#4C5362", "#F1F2F7", "#B6BBC8", "#A7B8EB", "#182033"),
            ThemeShape(8), iconShape = IconShape.Square, layout = Layout.List),
        Theme("sand", "Sand", false,
            palette(false, "#F6EFE4", "#FCF7EF", "#ECE2D4", "#CBBBA9", "#392C24", "#685343", "#914B2F", "#FFFFFF"),
            ThemeShape(12), iconStyle = IconStyle.Monogram, columns = 2),
        Theme("fjord", "Fjord", true,
            palette(true, "#232936", "#2D3545", "#394153", "#555F73", "#F2F4FA", "#C2CBDE", "#B0C7FF", "#202B45"),
            ThemeShape(8), iconStyle = IconStyle.FaviconTinted, iconShape = IconShape.Circle, layout = Layout.List),
        Theme("mono", "Mono", false,
            palette(false, "#F4F4F4", "#FCFCFC", "#E4E4E4", "#B6B6B6", "#151515", "#565656", "#83284B", "#FFFFFF"),
            ThemeShape(0), ThemeDensity.Compact, IconStyle.MonogramOutline, IconShape.Square, layout = Layout.List),
        Theme("terminal", "Terminal", true,
            palette(true, "#14120E", "#211D16", "#302A20", "#564836", "#F5EADB", "#C7B699", "#FFBA58", "#231A0D"),
            ThemeShape(0), ThemeDensity.Compact, IconStyle.Monogram, IconShape.None, ThemeFont.GeistMono, Layout.Compact),
        Theme("dusk", "Dusk", true,
            palette(true, "#201C31", "#2A263D", "#373149", "#554D68", "#F5EFFA", "#C7BBD6", "#C5AAF6", "#2D203B"),
            ThemeShape(12), iconStyle = IconStyle.FaviconTinted, columns = 2),
        Theme("porcelain", "Porcelain", false,
            palette(false, "#F5F3F9", "#FEFDFF", "#E9E6F0", "#C8C3D1", "#302C3A", "#645D70", "#665281", "#FFFFFF"),
            ThemeShape(20), iconShape = IconShape.Circle, fontFamily = ThemeFont.System, columns = 2),
    )
    val byId = all.associateBy(Theme::id)
}
