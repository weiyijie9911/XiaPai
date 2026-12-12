"""Hand-authored prototype landmarks. Regenerate poses/catalog.json with Python 3."""
import json
from pathlib import Path

# Camera left first, then camera right. Positions in percent of local template.
ORDER = [0, 12, 11, 14, 13, 16, 15, 24, 23, 26, 25, 28, 27]
poses = []


def pose(key, name, scene, cue, arms, *, kind="full", face=(50, 9),
         shoulders=(28, 21, 72, 21), hips=(35, 50, 65, 50),
         legs=(34, 72, 66, 72, 29, 95, 72, 95), ratio=0.38):
    if kind == "half":
        ratio = 0.71
        shoulders, hips, legs = (24, 36, 76, 36), (31, 92, 69, 92), ()
        face = (face[0], 16)
    elif kind == "seat":
        ratio = 0.62
        face, shoulders, hips = (face[0], 12), (30, 27, 70, 27), (33, 64, 67, 64)
    flat = face + shoulders + arms + hips + legs
    assert len(flat) == (18 if kind == "half" else 26)
    assert all(0 <= x <= 100 for x in flat)
    points = {str(i): [a / 100, b / 100] for i, a, b in zip(ORDER, flat[::2], flat[1::2])}
    poses.append(dict(id=key, name=name, scene=scene, cue=cue, kind=kind,
                      ratio=ratio, points=points))


pose("hall_turn", "走廊回头", "走廊", "身体稍微侧转，左手扶肩带，回头看镜头",
     (21, 36, 78, 35, 16, 49, 63, 24), face=(55, 9), shoulders=(32, 22, 67, 20),
     hips=(38, 50, 64, 49), legs=(34, 73, 64, 72, 31, 95, 81, 93))
pose("tree_step", "树下迈步", "树荫", "右脚往前迈一步，双臂自然摆动",
     (26, 36, 81, 35, 33, 47, 87, 47), face=(46, 9),
     legs=(26, 72, 68, 73, 14, 95, 81, 92), ratio=0.44)
pose("wave", "抬手招呼", "街角", "左手举到耳边打招呼，另一只手自然垂下",
     (23, 36, 88, 27, 26, 49, 82, 12), legs=(36, 72, 62, 72, 37, 95, 75, 95))
pose("window_chin", "窗边托腮", "室内", "面向窗边，右手轻托下巴，左手扶住手肘",
     (22, 63, 79, 64, 40, 25, 28, 65), kind="half", face=(46, 16))
pose("steps_rest", "台阶小坐", "台阶", "坐在台阶边，双手轻放膝上，小腿向两边分开",
     (23, 47, 78, 47, 24, 63, 75, 63), kind="seat",
     legs=(24, 65, 75, 65, 17, 94, 83, 94))
pose("wall_pocket", "靠墙插袋", "墙边", "右手插袋，左腿放松，肩膀轻靠墙面",
     (15, 37, 75, 37, 34, 47, 72, 50), face=(45, 9),
     shoulders=(24, 20, 68, 23), legs=(34, 73, 61, 72, 32, 95, 79, 94))
pose("park_hips", "双手叉腰", "草坪", "双脚分开，双手撑腰，手肘打开",
     (10, 34, 90, 34, 33, 43, 67, 43), ratio=0.43,
     legs=(30, 72, 70, 72, 21, 95, 79, 95))
pose("rail_lean", "倚栏远望", "栏杆", "左臂搭在栏杆上，右脚交叉放到左脚前",
     (24, 36, 78, 30, 30, 47, 93, 30), shoulders=(33, 22, 69, 20),
     legs=(44, 72, 57, 73, 64, 94, 41, 95), face=(56, 9), ratio=0.47)
pose("path_open", "迎风展臂", "步道", "双臂向两边展开，肩膀放松，抬眼看远处",
     (24, 22, 76, 22, 5, 24, 95, 24), shoulders=(40, 21, 60, 21),
     hips=(44, 50, 56, 50), legs=(42, 73, 58, 73, 39, 95, 61, 95), ratio=1.02)
pose("street_cross", "交叉站立", "街角", "双手在身前交叠，左脚交叉靠前",
     (23, 36, 77, 36, 54, 44, 44, 45),
     legs=(43, 72, 56, 72, 60, 95, 40, 94))
pose("sky_reach", "向上伸展", "天空", "双手向头顶举起，微微打开成 V 形",
     (22, 18, 78, 18, 12, 4, 88, 4), shoulders=(34, 28, 66, 28),
     hips=(39, 54, 61, 54), legs=(36, 74, 64, 74, 29, 95, 71, 95),
     face=(50, 18), ratio=0.50)
pose("road_point", "指向远方", "街景", "右手指向画面左侧，左手轻搭腰间",
     (24, 19, 71, 35, 5, 15, 57, 43), shoulders=(39, 21, 65, 21),
     hips=(43, 50, 61, 50), legs=(39, 73, 66, 73, 34, 95, 72, 95),
     face=(47, 9), ratio=0.69)
pose("cafe_cup", "双手捧杯", "咖啡店", "双手捧到胸前，双肘自然放低",
     (19, 64, 81, 64, 46, 46, 54, 46), kind="half")
pose("sun_shade", "手搭眉间", "逆光", "右手搭在眉间挡光，头稍微侧转",
     (10, 28, 82, 64, 45, 10, 80, 88), kind="half", face=(55, 16))
pose("studio_fold", "抱臂侧看", "室内", "双臂松松交叉，眼睛看向画面左侧",
     (18, 66, 82, 64, 70, 52, 29, 54), kind="half", face=(45, 16))
pose("flower_cheeks", "双手捧脸", "花园", "双手抬到面颊两侧，手肘自然下垂",
     (14, 50, 86, 50, 34, 23, 66, 23), kind="half")
pose("portrait_hair", "轻理头发", "窗边", "左手轻理耳边头发，另一只手放松",
     (19, 66, 91, 40, 27, 89, 66, 15), kind="half")
pose("bench_side", "长椅侧坐", "长椅", "双膝朝画面右侧并拢，右手撑住椅面",
     (21, 46, 77, 48, 11, 64, 62, 60), kind="seat",
     legs=(52, 62, 76, 62, 61, 94, 85, 94))
pose("seat_think", "坐姿沉思", "台阶", "右手托腮，左手搭膝，双脚前后错开",
     (19, 42, 80, 46, 40, 18, 64, 61), kind="seat", face=(45, 12),
     legs=(22, 53, 69, 64, 23, 92, 81, 94))
pose("lawn_sit", "草地撑坐", "草坪", "双手向两侧撑地，一条腿放松伸出",
     (19, 47, 81, 47, 8, 65, 92, 65), kind="seat",
     legs=(26, 54, 62, 70, 29, 88, 80, 94))

if __name__ == "__main__":
    assert len(set(p["id"] for p in poses)) == len(poses)
    target = Path(__file__).parent / "poses" / "catalog.json"
    target.parent.mkdir(exist_ok=True)
    target.write_text("[\n  " + ",\n  ".join(json.dumps(p, ensure_ascii=False)
                                              for p in poses) + "\n]\n", encoding="utf-8")
