package com.geosearch.search.controller;

/** Complete answers for the description of the API: one result of VietMap and two of the sample places-basic.xlsx. */
final class SearchExamples {

    private static final String FIRST = """
            "source": "vietmap",
            "ref_id": "vm:STREET:1A2B",
            "distance": 0.8,
            "address": "Phường Chợ Quán, Thành phố Hồ Chí Minh",
            "name": "Trần Phú",
            "display": "Trần Phú, Phường Chợ Quán, Thành phố Hồ Chí Minh",
            "boundaries": [
              {"type": 2, "id": 18700, "name": "Chợ Quán", "prefix": "Phường", "full_name": "Phường Chợ Quán"},
              {
                "type": 0,
                "id": 12,
                "name": "Hồ Chí Minh",
                "prefix": "Thành phố",
                "full_name": "Thành phố Hồ Chí Minh"
              }
            ],
            "categories": [],
            "entry_points": [],
            "data_old": null,
            "data_new": null,
            "point": null""";

    private static final String SECOND = """
            "source": "dataset",
            "ref_id": "HM-00074",
            "distance": 7.946,
            "address": "319 Điện Biên Phủ, Xã Minh Thạnh, Thành phố Hồ Chí Minh",
            "name": "Siêu Thị Mini Mỹ Hạnh Trần Phú",
            "display": "Siêu Thị Mini Mỹ Hạnh Trần Phú, 319 Điện Biên Phủ, Xã Minh Thạnh, Thành phố Hồ Chí Minh",
            "boundaries": [
              {"type": 2, "id": 13324, "name": "Minh Thạnh", "prefix": "Xã", "full_name": "Xã Minh Thạnh"},
              {
                "type": 0,
                "id": 12,
                "name": "Hồ Chí Minh",
                "prefix": "Thành phố",
                "full_name": "Thành phố Hồ Chí Minh"
              }
            ],
            "categories": [],
            "entry_points": [],
            "data_old": null,
            "data_new": null,
            "point": "10.718067,106.742185\"""";

    private static final String THIRD = """
            "source": "dataset",
            "ref_id": "HM-00066",
            "distance": 24.2375,
            "address": "368 Phan Đình Phùng, Xã An Phước, Tỉnh Đồng Nai",
            "name": "Nhà Thuốc Tân Tiến Trần Phú",
            "display": "Nhà Thuốc Tân Tiến Trần Phú, 368 Phan Đình Phùng, Xã An Phước, Tỉnh Đồng Nai",
            "boundaries": [
              {"type": 2, "id": 7959, "name": "An Phước", "prefix": "Xã", "full_name": "Xã An Phước"},
              {"type": 0, "id": 23, "name": "Đồng Nai", "prefix": "Thành phố", "full_name": "Thành phố Đồng Nai"}
            ],
            "categories": [],
            "entry_points": [],
            "data_old": null,
            "data_new": null,
            "point": "10.931716,106.857136\"""";

    private static final String START = """
            {
              "query": "tran phu",
              "results": [
                {
            """;
    private static final String NEXT = """

                },
                {
            """;
    private static final String END = """

                }
              ],
              "total": {"dataset": 8, "vietmap": 1},
              "dataset_error": null,
              "vietmap_error": null""";

    static final String AUTOCOMPLETE = START + FIRST + NEXT + SECOND + NEXT + THIRD + END + "}";

    static final String SEARCH = START + FIRST + """
            ,
            "score": 0.9735,
            "match": "exact",
            "signals": {"text": 1.0, "phrase": 1.0, "distance": 0.9259, "region": null, "exact": 1.0}""" + NEXT + SECOND + """
            ,
            "score": 0.7155,
            "match": "name",
            "signals": {"text": 1.0, "phrase": 0.6, "distance": 0.5572, "region": null, "exact": null}""" + NEXT + THIRD + """
            ,
            "score": 0.605,
            "match": "name",
            "signals": {"text": 1.0, "phrase": 0.6, "distance": 0.2921, "region": null, "exact": null}""" + END + """
            ,
            "weights": {
              "text": 0.4,
              "phrase": 0.3,
              "distance": 0.5,
              "region": 0.2,
              "exact": 0.2,
              "half_distance_km": 10.0
            }}""";

    private SearchExamples() {
    }
}
