// K2: dữ liệu mẫu phải đúng trường của PlaceDto.kt, đúng searchKey và đúng định dạng openHours.
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { describe, test } from "node:test";
import { PLACES, toSearchKey } from "../scripts/seedPlaces.ts";

const read = (path) => readFileSync(new URL(path, import.meta.url), "utf8");
const dto = read("../../app/src/main/java/vn/udn/ute/tripmate/data/remote/firestore/dto/PlaceDtos.kt");
const placeDto = dto.slice(dto.indexOf("data class PlaceDto("), dto.indexOf("\n)", dto.indexOf("data class PlaceDto(")));
const dtoFields = [...placeDto.matchAll(/val (\w+):/g)].map((m) => m[1]).sort();

describe("seedPlaces", () => {
  test("searchKey giống String.toSearchKey() của app (dùng chung dữ liệu test)", () => {
    for (const { input, expected } of JSON.parse(read("../../test-fixtures/search_key_cases.json"))) {
      assert.equal(toSearchKey(input), expected, input);
    }
  });

  test("mỗi địa điểm có đúng các trường của PlaceDto (createdAt gắn khi ghi)", () => {
    for (const { data } of PLACES) assert.deepEqual([...Object.keys(data), "createdAt"].sort(), dtoFields);
  });

  test("openHours, category, ID hợp lệ", () => {
    const categories = ["SIGHTSEEING", "FOOD", "BEACH", "CAFE", "HOTEL", "NIGHT_MARKET"];
    for (const { data } of PLACES) {
      assert.match(data.openHours, /^(Cả ngày|([01]\d|2[0-3]):[0-5]\d-(([01]\d|2[0-3]):[0-5]\d|24:00))$/, data.name);
      assert.ok(categories.includes(data.category), data.name);
      assert.ok(Number.isInteger(data.ticketPrice), data.name);
    }
    assert.equal(new Set(PLACES.map((p) => p.id)).size, PLACES.length);
  });
});
