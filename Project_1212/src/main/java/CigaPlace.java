public abstract class CigaPlace {
    private String name;
    private String address;
    private double latitude;
    private double longitude;

    public CigaPlace(String name, String address, double latitude, double longitude) {
        this.name = name;
        this.address = address;
        this.latitude = latitude;
        this.longitude = longitude;
    }

    public String getName() { return name; }
    public String getAddress() { return address; }
    public double getLatitude() { return latitude; }
    public double getLongitude() { return longitude; }

    public abstract String getTypeName();

    public double distanceFrom(double lat, double lon) {
        double r = 6371000;
        double dLat = Math.toRadians(latitude - lat);
        double dLon = Math.toRadians(longitude - lon);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat)) * Math.cos(Math.toRadians(latitude))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return r * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }

    public double distanceFrom(CigaPlace other) {
        return distanceFrom(other.getLatitude(), other.getLongitude());
    }

    public String toString() {
        return name + " (" + address + ")";
    }
}