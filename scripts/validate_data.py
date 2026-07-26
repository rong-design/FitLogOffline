from pathlib import Path
import csv

ROOT = Path(__file__).resolve().parents[1]
KJ_PER_KCAL = 4.184

def load(name, expected):
    path = ROOT / "data" / name
    with path.open(encoding="utf-8") as handle:
        rows = list(csv.DictReader(handle, delimiter="\t"))
    assert len(rows) == expected, (name, len(rows), expected)
    ids = [row["id"] for row in rows]
    names = [row["name"] for row in rows]
    assert len(ids) == len(set(ids)), f"{name}: duplicate IDs"
    assert len(names) == len(set(names)), f"{name}: duplicate names"
    assert all(row["id"].strip() and row["name"].strip() for row in rows)
    return rows

exercises = load("exercises.tsv", 30)
foods = load("food_ingredients.tsv", 65)

required_exercise = {
    "primaryMuscle","equipment","pattern","recordType","sourceType",
    "extraLoadAllowed","weightedExercise","perSideWeight",
}
assert required_exercise <= exercises[0].keys()
assert all(all(row[key].strip() for key in required_exercise) for row in exercises)
assert all(row["recordType"] in {"重量×次数","单边重量×次数","自重×次数","自重加负重×次数"} for row in exercises)
assert all(row["bodyweight"] == "1" or row["recordType"] != "自重×次数" for row in exercises)

required_food = {
    "category","state","unit","energyKj","protein","carbs","fat","fiber",
    "sodiumMg","source","confidence",
}
assert required_food <= foods[0].keys()
for row in foods:
    assert all(row[key].strip() for key in required_food - {"sodiumMg"})
    energy_kj = float(row["energyKj"])
    kcal = energy_kj / KJ_PER_KCAL
    protein, carbs, fat, fiber = (float(row[key]) for key in ("protein","carbs","fat","fiber"))
    sodium = float(row["sodiumMg"]) if row["sodiumMg"].strip() else None
    assert 0 <= energy_kj <= 4_200
    assert all(0 <= value <= 100 for value in (protein, carbs, fat, fiber))
    assert protein + carbs + fat <= 105
    assert sodium is None or 0 <= sodium <= 40_000
    macro_kcal = protein * 4 + carbs * 4 + fat * 9
    assert abs(kcal - macro_kcal) <= max(30, kcal * 0.15), (
        row["name"], kcal, macro_kcal
    )

assert sum(bool(row["sodiumMg"].strip()) for row in foods) == 62
assert {row["name"] for row in foods if not row["sodiumMg"].strip()} == {
    "乳清蛋白粉（熊猫酸奶味）",
    "乳清蛋白粉（熊猫原味）",
    "豌豆蛋白粉",
}
assert next(row for row in foods if row["name"] == "食盐")["sodiumMg"] == "39300"
print("OK exercises=30 foods=65 energy=kJ sodium=62/65 macro-check=passed")
