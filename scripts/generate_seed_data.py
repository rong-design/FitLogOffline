"""Generate the curated built-in seed data supplied in fitlog_07-25.xlsx."""
from pathlib import Path
import csv
import hashlib

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "app" / "src" / "main" / "assets"
DATA = ROOT / "data"
ASSETS.mkdir(parents=True, exist_ok=True)
DATA.mkdir(exist_ok=True)

EXERCISE_SOURCE = "用户提供表格 fitlog_07-25.xlsx"
FOOD_SOURCE = "中国食物成分表与 USDA FoodData Central 交叉核对"
PRODUCT_SOURCE = "用户提供产品标签 fitlog_07-25.xlsx"

# id, name, pinyin, muscle, equipment, compound, unilateral, bodyweight,
# extra-load, record type, weighted exercise, per-side weight, movement pattern
exercises = [
    ("user-ex-0d8af583-b207-4242-a2c9-da07ae96d5f3","上斜哑铃卧推","shangxieyalingwotui","胸部","哑铃",1,0,0,0,"单边重量×次数",0,1,"水平推"),
    ("user-ex-e0582dd9-cce4-407e-8b9a-be186160eeae","仰卧举腿","yangwojutui","腹部","自重",0,0,1,0,"自重×次数",0,0,"躯干屈曲"),
    ("user-ex-2e2b6725-9a37-4e69-a5b3-68f5553fdd7d","双杠臂屈伸（负重）","shuanggangbiqushenfuzhong","肱三头肌，下胸","双杠",1,0,0,1,"自重加负重×次数",1,0,"垂直推"),
    ("user-ex-7e3365b6-f1a3-42fe-a8b5-7625c0d49444","平板哑铃卧推","pingbanyalingwotui","胸部","哑铃",1,0,0,0,"单边重量×次数",0,1,"水平推"),
    ("user-ex-ffdbc651-b323-40c4-af7a-b0f7d5c17135","平板哑铃飞鸟","pingbanyalingfeiniao","胸部","哑铃",0,0,0,0,"单边重量×次数",0,1,"胸部内收"),
    ("user-ex-ef9e375b-cb11-4059-ba99-c55b8affd2ec","平板杠铃卧推","pingbanganglingwotui","胸部","杠铃",1,0,0,0,"重量×次数",0,0,"水平推"),
    ("user-ex-081609b6-efa7-4491-b305-013767155798","悬垂举腿","xuanchuijutui","腹部","单杠",0,0,1,0,"自重×次数",0,0,"躯干屈曲"),
    ("user-ex-1853db08-a74b-4ca7-b735-c6710f2cdf0e","窄距卧推","zhaijuwotui","胸部，肱三头肌","杠铃",1,0,0,0,"重量×次数",0,0,"水平推"),
    ("user-ex-0871bc3e-3a98-452a-af0e-7b6829398b54","站姿绳索三头肌下压","zhanzishengsuosantoujixia","肱三头肌","龙门架",0,0,0,0,"重量×次数",0,0,"肘伸"),
    ("user-ex-e4b45dd6-9363-4e28-807f-4d99b9282bfd","蝴蝶机夹胸","hudiejijiaxiong","胸部","固定器械",0,0,0,0,"单边重量×次数",0,1,"胸部内收"),
    ("user-ex-70099832-ea80-4d29-9838-1e6cd6790427","龙门架夹胸","longmenjiajiaxiong","胸部","龙门架",0,0,0,0,"单边重量×次数",0,1,"胸部内收"),
    ("user-ex-beabd24b-e82d-4208-98e8-3874c1279c56","负重引体向上","fuzhongyintixiangshang","背部，肱二头肌","单杠",1,0,0,1,"自重加负重×次数",1,0,"垂直拉"),
    ("user-ex-9c5fff92-2f79-43c3-8abf-498fc112754a","杠铃划船","ganglinghuachuan","背部","杠铃",1,0,0,0,"重量×次数",0,0,"水平拉"),
    ("user-ex-f40dadc1-76e8-46a8-b808-dcb2a9cd9b17","器械分动式划船","qixiefendongshihuachuan","背部","固定器械",1,0,0,0,"单边重量×次数",0,1,"水平拉"),
    ("user-ex-5f8dc8b0-9a6e-47ab-85b2-43f01a2cb31d","窄距高位下拉","zhaijugaoweixiala","背部，肱二头肌","固定器械",1,0,0,0,"重量×次数",0,0,"垂直拉"),
    ("user-ex-21b5df7f-79e1-4a6d-bd98-9901e5cf5c68","龙门架直臂下压","longmenjiazhibixiaya","背部","龙门架",0,0,0,0,"重量×次数",0,0,"垂直拉"),
    ("user-ex-c4746757-e96f-4512-a579-66521dd90316","坐姿哑铃推肩","zuoziyalingtuijian","肩部","哑铃",1,0,0,0,"单边重量×次数",0,1,"垂直推"),
    ("user-ex-5ef963b0-a73b-4efe-9e57-c2929c18d230","阿诺德哑铃推举","anuodeyalingtuiju","肩部","哑铃",1,0,0,0,"单边重量×次数",0,1,"垂直推"),
    ("user-ex-f29e9e14-a9d1-4512-adec-13e21dd741d6","固定器械推肩","gudingqixietuijian","肩部","固定器械",1,0,0,0,"单边重量×次数",0,1,"垂直推"),
    ("user-ex-f11685e4-d12b-4c6c-b353-221310e416c2","绳索单边飞鸟","shengsuodanbianfeiniao","三角肌中束","龙门架",0,1,0,0,"单边重量×次数",0,1,"肩外展"),
    ("user-ex-8637ac62-1656-4e18-99d1-1c5858a885b7","绳索面拉","shengsuomianla","三角肌后束，上背","龙门架",0,0,0,0,"重量×次数",0,0,"肩外旋"),
    ("user-ex-d0d63a7a-850e-4dec-a407-448ca5d7df14","杠铃深蹲","ganglingshendun","股四头肌，臀部","杠铃",1,0,0,0,"重量×次数",0,0,"深蹲"),
    ("user-ex-c6c3bef0-112e-4106-adba-27b9e0ecaf20","器械臀桥","qixietunqiao","臀部，腘绳肌","固定器械",1,0,0,0,"重量×次数",0,0,"髋伸"),
    ("user-ex-ef9a2448-34d1-44e8-abb2-90b5b5f5e900","器械跪姿单腿腿弯举","qixieguizidantuituiwanju","腘绳肌","固定器械",0,1,0,0,"单边重量×次数",0,1,"膝屈"),
    ("user-ex-cce96f51-1cb1-49cd-8008-27222203eded","器械站姿髋外展","qixiezhanzikuanwaizhan","臀中肌","固定器械",0,1,0,0,"单边重量×次数",0,1,"髋外展"),
    ("user-ex-9c99e22a-1af7-46f9-8357-473144db8a2b","器械二头弯举","qixieertouwanju","肱二头肌","固定器械",0,0,0,0,"重量×次数",0,0,"肘屈"),
    ("user-ex-5f0377f5-46b2-4ead-b0c8-9b837d0bec6e","哑铃锤式弯举","yalingchuishiwanju","肱二头肌，肱肌","哑铃",0,1,0,0,"单边重量×次数",0,1,"肘屈"),
    ("user-ex-cdfb071a-ec8f-4fe0-967b-0c1b1662de63","哑铃颈后臂屈伸","yalingjinghoubiqushen","肱三头肌","哑铃",0,0,0,0,"重量×次数",0,0,"肘伸"),
    ("user-ex-02f7643f-5f19-4f33-83a8-f4fbe26594a9","靠背绳索三头肌下压","kaobeishengsuosantoujixia","肱三头肌","龙门架",0,0,0,0,"重量×次数",0,0,"肘伸"),
    ("user-ex-721c8114-684c-47a4-a73a-57e20d025ecd","悬浮卷腹","xuanfujuanfu","腹部","自重",0,0,1,0,"自重×次数",0,0,"躯干屈曲"),
]

# id, name, alias, pinyin, category, kcal, protein, carbs, fat, fiber, sodium mg
# Sodium is null for branded supplements whose label sodium was not supplied.
foods = [
    ("fd0193","三文鱼","三文鱼","sanwenyu","水产",208,20.4,0,13.4,0,59),
    ("fd0373","上海青","上海青","shanghaiqing","蔬菜",18,1.7,2.7,0.3,1.1,65),
    ("fd0661","乳清蛋白粉（熊猫酸奶味）","乳清蛋白粉","ruqingdanbaifenxiongmaosuannaiwei","补剂",430.2,69,1.1,17,0,None),
    ("fd0662","乳清蛋白粉（熊猫原味）","乳清蛋白粉","ruqingdanbaifenxiongmaoyuanwei","补剂",443.16,72,0,17,0,None),
    ("fd0265","全脂牛奶","全脂牛奶","quanzhiniunai","乳制品",61,3.2,4.8,3.3,0,43),
    ("fd0337","北豆腐","北豆腐","beidoufu","豆制品",116,12.2,3.3,6.8,0.9,14),
    ("fd0385","大白菜","大白菜","dabaicai","蔬菜",13,1.2,2.2,0.2,1,9),
    ("fd0001","大米","大米","dami","谷物",346,7.4,77.9,0.8,0.7,5),
    ("fd0589","奇亚籽","奇亚籽","qiyazi","种子",486,16.5,42.1,30.7,34.4,16),
    ("fd0049","小麦面粉","面粉","xiaomaimianfen","谷物",359,12,73.6,1.5,3,2),
    ("fd0085","山药","山药","shanyao","薯类",57,1.9,12.4,0.2,0.8,9),
    ("fd0229","扇贝","扇贝","shanbei","海鲜",88,16.8,3.2,0.8,0,392),
    ("fd0289","无糖酸奶","原味酸奶","wutangsuanlai","乳制品",63,5.3,7,1.6,0,46),
    ("fd0565","杏仁","杏仁","xingren","坚果",579,21.2,21.6,49.9,12.5,1),
    ("fd0553","核桃","核桃","hetao","坚果",654,15.2,13.7,65.2,6.7,2),
    ("fd0625","橄榄油","橄榄油","ganlanyou","烹饪油",884,0,0,100,0,2),
    ("fd0505","橙子","橙子","chengzi","水果",47,0.9,11.8,0.1,2.4,0),
    ("fd0025","燕麦","燕麦","yanmai","谷物",377,15,66,6.7,10,3),
    ("fd0157","牛腩","牛腩","niunan","肉类",332,17.1,0,29.3,0,69),
    ("fd0145","牛腱","牛腱","niujian","肉类",113,20.1,0,3.5,0,63),
    ("fd0133","猪五花","五花肉","zhuwuhua","肉类",518,9.3,0,53,0,32),
    ("fd0121","猪里脊","里脊肉","zhuliji","肉类",143,20.2,0,6.2,0,53),
    ("fd0037","玉米","玉米","yumi","谷物",112,4,22.8,1.2,2.9,15),
    ("fd0445","生菜","生菜","shengcai","蔬菜",15,1.4,2.9,0.2,1.3,28),
    ("fd0649","白砂糖","白糖","baishatang","调味料",387,0,100,0,0,1),
    ("fd0013","糙米","糙米","caomi","谷物",348,7.7,75,2.7,3.4,5),
    ("fd0061","红薯","地瓜","hongshu","薯类",86,1.6,20.1,0.1,3,55),
    ("fd0325","红豆","赤小豆","hongdou","豆类",324,20.2,63.4,0.6,12.7,5),
    ("fd0313","绿豆","绿豆","lvdou","豆类",329,21.6,62,1.1,16.3,15),
    ("fd0169","羊腿肉","羊腿","yangtuirou","肉类",152,20.5,0,7.6,0,62),
    ("fd0673","一水肌酸","肌酸一水合物","yishuijisuan","补剂",0,0,0,0,0,0),
    ("fd0433","胡萝卜","胡萝卜","huluobo","蔬菜",41,0.9,9.6,0.2,2.8,69),
    ("fd0277","脱脂牛奶","脱脂奶","tuozhiniunai","乳制品",35,3.4,5,0.1,0,42),
    ("fd0577","芝麻","芝麻","zhima","种子",573,17.7,23.5,49.7,11.8,11),
    ("fd0601","花生油","花生油","huashengyou","烹饪油",884,0,0,100,0,0),
    ("fd0541","花生","花生米","huasheng","坚果",567,25.8,16.1,49.2,8.5,18),
    ("fd0481","苹果","苹果","pingguo","水果",52,0.3,13.8,0.2,2.4,1),
    ("fd0517","草莓","草莓","caomei","水果",32,0.7,7.7,0.3,2,1),
    ("fd0613","菜籽油","菜籽油","caiziyou","烹饪油",884,0,0,100,0,0),
    ("fd0361","菠菜","菠菜","bocai","蔬菜",23,2.9,3.6,0.4,2.2,79),
    ("fd0529","蓝莓","蓝莓","lanmei","水果",57,0.7,14.5,0.3,2.4,1),
    ("fd0217","虾仁","虾仁","xiaren","海鲜",87,18.6,0.8,0.8,0,119),
    ("fd0637","蜂蜜","蜂蜜","fengmi","调味料",304,0.3,82.4,0,0.2,4),
    ("fd0397","西兰花","西兰花","xilanhua","蔬菜",34,2.8,6.6,0.4,2.6,33),
    ("fd0421","西红柿","番茄","xihongshi","蔬菜",18,0.9,3.9,0.2,1.2,5),
    ("fd0349","豆浆","豆浆","doujiang","豆制品",31,3,1.2,1.6,0.6,51),
    ("fd0685","豌豆蛋白粉","豌豆蛋白粉","wandoudanbaifen","补剂",390,78,8,7,3,None),
    ("fd0469","金针菇","金针菇","jinzhengu","菌菇",32,2.7,7.8,0.3,2.7,3),
    ("fd0457","香菇","香菇","xianggu","菌菇",34,2.2,6.8,0.5,2.5,9),
    ("fd0493","香蕉","香蕉","xiangjiao","水果",89,1.1,22.8,0.3,2.6,1),
    ("fd0073","马铃薯","土豆","malingshu","薯类",77,2,17.5,0.1,2.2,6),
    ("fd0181","鲈鱼","鲈鱼","luyu","水产",105,18.6,0,3.4,0,68),
    ("fd0205","鳕鱼","鳕鱼","xueyu","水产",82,17.8,0,0.7,0,54),
    ("fd0097","鸡胸肉","鸡胸","jixiongrou","肉类",120,22.5,0,2.6,0,45),
    ("fd0109","鸡腿肉","鸡腿","jitui","肉类",181,18.3,0,11,0,81),
    ("fd0241","鸡蛋","鸡蛋","jidan","蛋类",143,12.6,0.7,9.5,0,142),
    ("fd0253","鸭蛋","鸭蛋","yadan","蛋类",185,12.8,1.5,13.8,0,146),
    ("fd0409","黄瓜","黄瓜","huanggua","蔬菜",15,0.7,3.6,0.1,0.5,2),
    ("fd0301","黄豆","大豆","huangdou","豆类",446,36.5,30.2,19.9,9.3,2),
    ("fd0697","牛肋排","牛肋条","niuleipai","肉类",123,18.6,0,5.4,0,55),
    ("fd0698","牛蹄筋","牛筋","niutijin","肉类",151,34.1,2.6,0.5,0,55),
    ("fd0699","猪肘","猪肘子","zhuzhou","肉类",317,17,0,28,0,85),
    ("fd0700","猪大肠","肥肠","zhudachang","肉类",196,6.9,0,18.7,0,67),
    ("fd0701","小龙虾","螯虾","xiaolongxia","海鲜",93,14.8,0,3.8,0,62),
    ("fd0702","食盐","盐","shiyan","调味料",0,0,0,0,0,39300),
]

def write(path, header, rows):
    with path.open("w", encoding="utf-8", newline="") as handle:
        writer = csv.writer(handle, delimiter="\t", lineterminator="\n")
        writer.writerow(header)
        writer.writerows(rows)

exercise_rows = []
for row in exercises:
    (item_id,name,pinyin,muscle,equipment,compound,unilateral,bodyweight,
     extra_load,record_type,weighted,per_side,pattern) = row
    aliases = name.replace("（负重）", "")
    exercise_rows.append([
        item_id,name,aliases,pinyin,pinyin[0],muscle,"",equipment,pattern,"中级",
        compound,unilateral,bodyweight,extra_load,record_type,"kg",weighted,per_side,
        EXERCISE_SOURCE,"保持躯干稳定，在可控范围内完成动作。","全程控制速度并保持自然呼吸。",
        "避免借力、关节锁死和失去中立位。","疼痛时立即停止；逐步增加负荷。",
    ])

food_rows = []
for row in foods:
    item_id,name,aliases,pinyin,category,kcal,protein,carbs,fat,fiber,sodium = row
    source = PRODUCT_SOURCE if category == "补剂" else FOOD_SOURCE
    food_rows.append([
        item_id,name,aliases,pinyin,pinyin[0],category,category,"生","g",
        round(kcal * 4.184, 2),protein,carbs,fat,fiber,
        "" if sodium is None else sodium,source,"中",0,
    ])

exercise_header = [
    "id","name","aliases","pinyin","initials","primaryMuscle","secondary","equipment",
    "pattern","difficulty","compound","unilateral","bodyweight","extraLoadAllowed",
    "recordType","weightUnit","weightedExercise","perSideWeight","sourceType",
    "instructions","tips","mistakes","safety",
]
food_header = [
    "id","name","aliases","pinyin","initials","category","subcategory","state","unit",
    "energyKj","protein","carbs","fat","fiber","sodiumMg","source","confidence","estimated",
]
write(ASSETS / "exercises.tsv", exercise_header, exercise_rows)
write(DATA / "exercises.tsv", exercise_header, exercise_rows)
write(ASSETS / "foods.tsv", food_header, food_rows)
write(DATA / "food_ingredients.tsv", food_header, food_rows)

digest = hashlib.sha256((ASSETS / "foods.tsv").read_bytes()).hexdigest()[:16]
print(f"generated exercises={len(exercise_rows)} foods={len(food_rows)} sha256={digest}")
