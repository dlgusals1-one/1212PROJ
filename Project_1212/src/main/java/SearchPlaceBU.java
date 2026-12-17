public class SearchPlaceBU extends CigaPlace {

    public SearchPlaceBU(String name, double latitude, double longitude) {
        super(name, "", latitude, longitude);
    }

    @Override
    public String getTypeName() {
        return "검색한 곳";
    }
}