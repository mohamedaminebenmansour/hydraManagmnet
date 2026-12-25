package tn.hydra.notice.push;

/** « Chrome sur Android »: enough to know which of my devices it is. The order matters: Edge also says « Chrome », and Chrome also says « Safari ». */
final class DeviceName {

    private DeviceName() {}

    static String of(String agent) {
        String a = agent == null ? "" : agent;
        String browser = a.contains("Edg") ? "Edge" : a.contains("SamsungBrowser") ? "Samsung Internet" : a.contains("Firefox") ? "Firefox" : a.contains("Chrome") ? "Chrome"
                : a.contains("Safari") ? "Safari" : "Navigateur";
        String system = a.contains("Android") ? "Android" : a.contains("iPhone") ? "iPhone" : a.contains("iPad") ? "iPad" : a.contains("Windows") ? "Windows"
                : a.contains("Mac OS") ? "Mac" : a.contains("Linux") ? "Linux" : "";
        return system.isEmpty() ? browser : browser + " sur " + system;
    }
}
