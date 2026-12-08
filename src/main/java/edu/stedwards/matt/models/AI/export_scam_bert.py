from pathlib import Path
from importlib import import_module
import shutil
try:
    torch = import_module("torch")
except ModuleNotFoundError as exc:
    raise RuntimeError("PyTorch is required to export this model; install it in the active Python environment.") from exc

try:
    transformers = import_module("transformers")
    BertForSequenceClassification = transformers.BertForSequenceClassification
    BertTokenizerFast = transformers.BertTokenizerFast
except ModuleNotFoundError as exc:
    raise RuntimeError("Transformers is required to export this model; install it in the active Python environment.") from exc

MODEL_ID = "AventIQ-AI/BERT-Spam-Job-Posting-Detection-Model"
OUT_DIR = Path("src/main/java/edu/stedwards/matt/models/AI/scam-bert")
OUT_DIR.mkdir(parents=True, exist_ok=True)

tokenizer = BertTokenizerFast.from_pretrained(MODEL_ID)
model = BertForSequenceClassification.from_pretrained(MODEL_ID)
model.eval()

# Save tokenizer files including vocab.txt
tokenizer.save_pretrained(OUT_DIR)

# Export 128-token ONNX graph matching the model's max sequence length
dummy_text = "Sample remote software engineering job posting."
encoded = tokenizer(
    dummy_text,
    padding="max_length",
    truncation=True,
    max_length=128,
    return_tensors="pt",
)

input_ids = encoded["input_ids"].contiguous()
attention_mask = encoded["attention_mask"].contiguous()
token_type_ids = encoded["token_type_ids"].contiguous()

onnx_path = OUT_DIR / "model.onnx"

export_kwargs = dict(
    model=model,
    args=(input_ids, attention_mask, token_type_ids),
    f=str(onnx_path),
    input_names=["input_ids", "attention_mask", "token_type_ids"],
    output_names=["logits"],
    dynamic_axes={
        "input_ids": {0: "batch_size"},
        "attention_mask": {0: "batch_size"},
        "token_type_ids": {0: "batch_size"},
        "logits": {0: "batch_size"},
    },
    opset_version=14,
)

# Prefer legacy TorchScript exporter (dynamo=False) when supported so it behaves
# consistently across PyTorch versions and avoids dynamo export issues.
try:
    torch.onnx.export(**export_kwargs, dynamo=False)
except TypeError:
    torch.onnx.export(**export_kwargs)

# Ensure vocab.txt exists in OUT_DIR
vocab_dest = OUT_DIR / "vocab.txt"
if not vocab_dest.exists() and tokenizer.vocab_file and Path(tokenizer.vocab_file).exists():
    shutil.copyfile(tokenizer.vocab_file, vocab_dest)

print("Exported ONNX:", onnx_path.resolve())
data_path = OUT_DIR / "model.onnx.data"
if data_path.exists():
    print("External weights:", data_path.resolve())
print("Vocab file:   ", vocab_dest.resolve())

# sanity check if onnxruntime is installed in the Python export env
try:
    import importlib

    ort = importlib.import_module("onnxruntime")

    sess = ort.InferenceSession(str(onnx_path), providers=["CPUExecutionProvider"])
    feeds = {}
    for inp in sess.get_inputs():
        if inp.name == "input_ids":
            feeds[inp.name] = input_ids.numpy()
        elif inp.name == "attention_mask":
            feeds[inp.name] = attention_mask.numpy()
        elif inp.name == "token_type_ids":
            feeds[inp.name] = token_type_ids.numpy()
    logits = sess.run(None, feeds)[0]
    print("ONNX Runtime check passed. Logits shape:", logits.shape)
except ImportError:
    pass