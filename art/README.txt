Original artwork and display type for GeckoLens. Run in a working directory with Python 3, numpy, scipy, Pillow and fontTools.
python gecko.py .
python costumes.py .
python motion.py ../app/src/main/res/raw
python widget_motion.py
python valley.py
python face.py
The first two render the 3D model, masks, rank variations and props. Motion renders idle, scan, wave, alert, wink, bubble and dance poses for each colorway. The last two create the landscape and font, respectively. The app uses only the pre-rendered assets. The launcher and widget reuse crops of the same assets.
