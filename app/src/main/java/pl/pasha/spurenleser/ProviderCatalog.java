package pl.pasha.spurenleser;

public final class ProviderCatalog {
    public record Profile(String name, String apn, String username, String password, String source, String note) {
        @Override public String toString() { return name; }
    }
    public static final String VERIFIED = "2026-12-02";
    public static final Profile[] POLAND = {
        new Profile("Выбрать оператора / вручную", "", "", "", "", "Настройки зависят от SIM и тарифа."),
        new Profile("Virgin Mobile PL", "virgin-internet", "", "", "https://virginmobile.pl/pomoc-techniczna", "Профиль новой платформы Virgin. Для иной SIM проверьте настройки оператора."),
        new Profile("Play", "internet", "", "", "https://www.play.pl/play-expert/porady/jak-ustawic-apn-w-routerze-dla-internetu-na-karte", "Обычный интернет; не тариф со специальным публичным IP."),
        new Profile("T-Mobile Polska", "internet", "", "", "https://www.t-mobile.pl/blog/konfiguracja-internetu-w-telefonie", "Обычный IPv4-профиль без логина и пароля."),
        new Profile("Plus", "internet", "", "", "https://www.plus.pl/documents/59602/cf430c49-360f-4ae4-b64a-3901b86538a1", "Стандартный APN Internet. Корпоративный APN может отличаться."),
        new Profile("Orange Polska · IPv4", "internet", "internet", "internet", "https://www.orange.pl/omnibook/konfiguracja-internetu-mms-sms-w-telefonie", "IPv4-профиль; уточните параметры конкретной SIM у Orange.")
    };
    public static final int[] INTERVALS = {5, 10, 15, 30, 60, 120, 300, 600, 900, 1800, 3600};
    private ProviderCatalog() { }
}
