"""Portable exact total variation distance. This graph has no learned weights."""
from pathlib import Path
import onnx
from onnx import TensorProto, helper as h


def export(path):
    graph = h.make_graph([
        h.make_node("Sub", ["scan", "reference"], ["delta"]),
        h.make_node("Abs", ["delta"], ["magnitude"]),
        h.make_node("ReduceSum", ["magnitude"], ["l1"], keepdims=0),
        h.make_node("Mul", ["l1", "half"], ["distance"])
    ], "sd-mel-1", [h.make_tensor_value_info(k, TensorProto.FLOAT, [48]) for k in ("scan", "reference")],
        [h.make_tensor_value_info("distance", TensorProto.FLOAT, [])],
        [h.make_tensor("half", TensorProto.FLOAT, [], [0.5])])
    model = h.make_model(graph, opset_imports=[h.make_opsetid("", 17)], ir_version=9)
    onnx.checker.check_model(model)
    path.parent.mkdir(parents=True, exist_ok=True)
    onnx.save(model, path)


if __name__ == "__main__":
    export(Path("android-app/app/src/main/assets/distance.onnx"))
