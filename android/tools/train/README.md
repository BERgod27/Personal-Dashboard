# Training the tutor

Gemma 4 E2B learns from made-up examples of what people write in the app. Nothing here is anyone's own data.

1. `node examples.mjs > /tmp/examples.json` makes the examples and the test, and checks each with the app's own rules.
2. `python render.py /tmp/examples.json <the app's model.litertlm>` writes them to `data.json`, with the instructions exactly as the app's engine puts them.
3. `treinar-tutor.ipynb` runs `train.py` on a free graphics card at Kaggle and gives `tutor-lora.zip`. It fetches its files from a fixed commit: change that in the notebook when they change. It starts from the weights in the app's own file, with the rounding that the phone does between its layers (`phone.py`), so what is learned fits there.
4. `python graft.py <the app's model.litertlm> lora.safetensors taught.litertlm tutor-lesson.bin` puts what was learned behind what is in the app's own file, which stays as it is. `tutor-lesson.bin` goes to `android/app/src/main/assets/`, and the app does the same with the file that is already on the phone.
5. `python evaluate.py taught.litertlm out.json` does the test with the app's engine, and `python score.py` counts. `today.json` has the same test for the model without the lesson.

The training of 2027-01-01 took the test on the app's engine from 127 to 138 of 159 (149 in training, which still started from a differently rounded version of the model). Both the examples and the test are made up in the same style, so they say less about what people really write.

`convert.py` makes a whole new file out of Google's weights instead, a second download of 2.7 GB. It isn't needed for a lesson.

Steps 1 and 2 have to run again when the instructions in `js/tutor-actions.js` or `js/tutor-assistant.js` change.
