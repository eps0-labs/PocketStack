package io.github.eps0labs.pocketstack.domain;

public record QuickStackRuleConfig(boolean matchComponentsStrict, boolean includeHotbar) {
    public static QuickStackRuleConfig defaults() {
        return new QuickStackRuleConfig(true, false);
    }
}
