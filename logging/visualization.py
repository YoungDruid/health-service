"""Create a Kibana 7.17 stacked histogram for the user service."""
import json
import sys
from urllib.request import Request, urlopen

title = "User CRUD — события по уровням"
state = {
    "title": title, "type": "histogram",
    "params": {"addLegend": True, "addTooltip": True, "legendPosition": "right",
               "seriesParams": [{"show": True, "type": "histogram", "mode": "stacked",
                                 "data": {"id": "1", "label": "Count"}, "valueAxis": "ValueAxis-1"}]},
    "aggs": [
        {"id": "1", "enabled": True, "type": "count", "schema": "metric", "params": {}},
        {"id": "2", "enabled": True, "type": "date_histogram", "schema": "segment",
         "params": {"field": "@timestamp", "useNormalizedEsInterval": True, "interval": "auto", "min_doc_count": 0}},
        {"id": "3", "enabled": True, "type": "terms", "schema": "group",
         "params": {"field": "level.keyword", "size": 5, "order": "desc", "orderBy": "1"}}
    ]
}
source = {"indexRefName": "kibanaSavedObjectMeta.searchSourceJSON.index",
          "query": {"language": "kuery", "query": 'service: "user-service"'}, "filter": []}
body = {"attributes": {"title": title, "visState": json.dumps(state), "uiStateJSON": "{}",
                       "kibanaSavedObjectMeta": {"searchSourceJSON": json.dumps(source)}},
        "references": [{"type": "index-pattern", "id": "users-logs", "name": source["indexRefName"]}]}
url = sys.argv[1] + "/api/saved_objects/visualization/users-levels?overwrite=true"
with urlopen(Request(url, json.dumps(body).encode(), {"Content-Type": "application/json", "kbn-xsrf": "demo"}), timeout=60) as response:
    print(json.load(response)["id"])
