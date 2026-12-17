public class SmokingZone extends CigaPlace {
    private int id; //DB 번호

    public SmokingZone(int id, String name, String address, double latitude, double longitude) {
        super(name, address, latitude, longitude); //부모 생성자
        this.id = id;
    }

    public int getId() { return id; }

    @Override
    public String getTypeName() {
        return "흡연구역";
    }
}