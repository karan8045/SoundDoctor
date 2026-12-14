import math

import librosa
import numpy as np
from scipy import signal
from scipy.stats import kurtosis
from scipy.spatial.distance import mahalanobis
from sklearn.covariance import LedoitWolf

RATE = 16000
LENGTH = 10 * RATE


def mono(x, rate):
    x = np.asarray(x, dtype=np.float64)
    if x.ndim == 2:
        x = x.mean(axis=1)
    if x.ndim != 1 or not np.isfinite(x).all() or not 8000 <= rate <= 96000:
        raise ValueError("invalid input")
    factor = math.gcd(rate, RATE)
    return signal.resample_poly(x, RATE // factor, rate // factor)


def segments(x):
    for start in range(0, len(x) - LENGTH + 1, LENGTH):
        yield x[start:start + LENGTH]


def augment(x, rng):
    # Bounded gain, time shift, resampling pitch shift, early reflections and Gaussian noise.
    ratio = rng.uniform(.98, 1.02)
    y = signal.resample(x, int(len(x) / ratio))
    y = np.resize(y, len(x))
    y = np.roll(y, rng.integers(-RATE, RATE)) * rng.uniform(.7, 1.2)
    impulse = np.zeros(1600)
    impulse[0] = 1
    impulse[rng.integers(160, 1500, 3)] = rng.uniform(.02, .13, 3)
    y = signal.fftconvolve(y, impulse)[:len(y)]
    return np.clip(y + rng.normal(0, np.std(y) * 10 ** (-rng.uniform(15, 35) / 20), len(y)), -1, 1)


def features(x, kind, denoise=False):
    if len(x) != LENGTH or not np.isfinite(x).all() or np.std(x) < 1e-6:
        raise ValueError("invalid segment")
    x = x - x.mean()
    rms = np.sqrt(np.mean(x**2))
    lo, hi = {"pump": (25, 7500), "fan": (20, 7500), "motor": (20, 7700)}[kind]
    y = signal.sosfilt(signal.butter(2, (lo, hi), btype="bandpass", fs=RATE, output="sos"), x / np.max(np.abs(x)))
    freq, _, stft = signal.stft(y, RATE, window="hann", nperseg=1024, noverlap=512, boundary=None, padded=False)
    power = np.abs(stft) ** 2
    if denoise:
        power = np.maximum(power - .5 * np.percentile(power, 10, axis=1, keepdims=True), 0)
    p = power.mean(axis=1)
    p /= p.sum()
    centroid = p @ freq
    bank = librosa.filters.mel(sr=RATE, n_fft=1024, n_mels=48, htk=True, norm=None)
    mel = np.log(1e-10 + bank @ power)
    mfcc = librosa.feature.mfcc(S=mel, n_mfcc=13)
    peak = int(p.argmax())
    envelope = np.abs(signal.hilbert(y))
    lag = max(1, round(RATE / max(freq[peak], 1)))
    statistics = np.array([rms, np.mean(np.diff(np.signbit(x))), centroid,
        np.sqrt(p @ (freq - centroid)**2), freq[np.searchsorted(p.cumsum(), .85)],
        np.linalg.norm(np.diff(np.sqrt(power), axis=1), axis=0).mean(),
        np.max(np.abs(x)) / rms, kurtosis(x, fisher=False), -p @ np.log(p + 1e-12),
        freq[peak], p[peak::max(1, peak)].sum(), y[:-lag] @ y[lag:] / (y @ y),
        envelope.mean(), envelope.std()])
    embedding = np.concatenate([statistics, mel.mean(1), mel.std(1), mfcc.mean(1), mfcc.std(1)])
    # Reduce the time dimension without discarding the tail.
    image = np.stack([part.mean(axis=1) for part in np.array_split(mel, 64, axis=1)], axis=-1)
    return embedding.astype("float32"), image.astype("float32")


def personalized(sample, healthy):
    reference = healthy.mean(axis=0)
    result = {"l2": float(np.linalg.norm(sample - reference)),
              "cosine": float(sample @ reference / max(1e-12, np.linalg.norm(sample)*np.linalg.norm(reference)))}
    if len(healthy) >= 10:
        precision = LedoitWolf().fit(healthy).precision_
        result["mahalanobis"] = float(mahalanobis(sample, reference, precision))
    return result
