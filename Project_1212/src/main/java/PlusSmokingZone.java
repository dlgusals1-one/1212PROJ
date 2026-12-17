public class PlusSmokingZone extends CigaPlace {
    private int id;
    private int ownerId;
    private String ownerName;
    private String status;

    public PlusSmokingZone(int id, String name, String address, double latitude, double longitude, int ownerId, String ownerName, String status) {
        super(name, address, latitude, longitude);
        this.id = id;
        this.ownerId = ownerId;
        this.ownerName = ownerName;
        this.status = status;
    }

    public int getId() { return id; }
    public int getOwnerId() { return ownerId; }
    public String getOwnerName() { return ownerName; }
    public String getStatus() { return status; } // 상태를 밖에서 읽을 수 있는 기능

    @Override
    public String getTypeName() {
        return "사용자 등록 흡연구역";
    }
}