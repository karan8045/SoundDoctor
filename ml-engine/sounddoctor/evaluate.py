import numpy as np
from sklearn import metrics


def evaluate(y, scores, threshold):
    pred = np.asarray(scores) >= threshold
    tn, fp, fn, tp = metrics.confusion_matrix(y, pred, labels=[0, 1]).ravel()
    precision, recall, _ = metrics.precision_recall_curve(y, scores)
    return dict(precision=metrics.precision_score(y, pred, zero_division=0),
                recall=metrics.recall_score(y, pred, zero_division=0),
                f1=metrics.f1_score(y, pred, zero_division=0),
                roc_auc=metrics.roc_auc_score(y, scores), pr_auc=metrics.auc(recall, precision),
                fpr=fp/(fp+tn), fnr=fn/(fn+tp), confusion=[[int(tn), int(fp)], [int(fn), int(tp)]])


def threshold(y, scores):
    precision, recall, cut = metrics.precision_recall_curve(y, scores)
    f1 = 2 * precision * recall / np.maximum(precision + recall, 1e-10)
    return float(cut[f1[:-1].argmax()])
