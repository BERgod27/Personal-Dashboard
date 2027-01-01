# Training the tutor

Gemma 4 E2B learns from made-up examples of what people write in the app. Nothing here is anyone's own data.

1. `node examples.mjs > /tmp/examples.json` makes the examples and the test, and checks each with the app's own rules.
2. `python render.py /tmp/examples.json <the app's model.litertlm>` writes them to `data.json`, with the instructions exactly as the app's engine puts them.
3. `treinar-tutor.ipynb` runs `train.py` on a free graphics card at Kaggle and gives `tutor-lora.zip`. It fetches its files from a fixed commit: change that in the notebook when they change.
4. `python convert.py <folder of Google's weights> tutor.litertlm --lora lora.safetensors` makes the file for the phone.
5. `python evaluate.py tutor.litertlm` does the test with the app's engine. `today.json` has the same test for the model that the app uses now.

Steps 1 and 2 have to run again when the instructions in `js/tutor-actions.js` or `js/tutor-assistant.js` change.
